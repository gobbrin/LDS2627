import { Component, DestroyRef, inject, Injector, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { ErroApi } from '../../core/erro-api';
import { NotificacaoUiService } from '../../core/notificacao-ui.service';
import { ErroFormularioComponent } from '../../shared/erro-formulario.component';
import { focarDepoisDeDesenhar, focarPrimeiroInvalido } from '../../shared/focar';
import { igualA, palavraPasseForte } from '../../shared/validadores';
import { AutenticacaoApiService } from './autenticacao-api.service';

type Campo = 'nome' | 'email' | 'password' | 'confirmacao';

/** Conta criada (202): email usado e mensagem da API, mostrados no lugar do formulário. */
interface ContaCriada {
  email: string;
  mensagem: string;
}

const REGRA_PASSWORD = 'Usa pelo menos 8 caracteres, com uma letra e um dígito.';

const MENSAGENS: Record<Campo, Record<string, string>> = {
  nome: {
    required: 'Indica o teu nome.',
    pattern: 'Indica o teu nome.',
    maxlength: 'O nome tem no máximo 100 caracteres.',
  },
  email: {
    required: 'Indica o teu email académico.',
    email: 'Indica um email válido.',
  },
  password: {
    required: 'Indica uma palavra-passe.',
    minlength: REGRA_PASSWORD,
    palavraPasseFraca: REGRA_PASSWORD,
  },
  confirmacao: {
    required: 'Repete a palavra-passe.',
    diferente: 'As palavras-passe não coincidem.',
  },
};

// Recolhe os dados do registo e orienta o utilizador para a confirmação por email (RF-F001-02 e RF-F001-06).
@Component({
  selector: 'app-registo-page',
  imports: [ReactiveFormsModule, RouterLink, ErroFormularioComponent],
  template: `<section class="auth-card">
    @if (contaCriada(); as conta) {
      <p class="eyebrow">CONTA CRIADA</p>
      <h1 id="titulo-conta-criada" tabindex="-1">Verifica o teu email.</h1>
      <p class="notice" role="status">{{ conta.mensagem }}</p>
      <!-- O email segue em segundo plano (I112): a página não sabe se o envio correu bem (UC-F001-01 E5). -->
      <p class="muted">
        Pedimos o envio da ligação para {{ conta.email }}. É válida durante 24 horas.
      </p>
      <p class="muted">
        A ligação não chegou em alguns minutos?
        <a routerLink="/reenviar-confirmacao" [state]="{ email: conta.email }">Pede uma nova</a>
      </p>
      <a routerLink="/entrar">Ir para a página de entrada</a>
    } @else {
      <p class="eyebrow">JUNTA-TE À COMUNIDADE</p>
      <h1>Cria a tua conta.</h1>
      <p class="muted">
        Usa o email da tua instituição de ensino. Antes de entrares, terás de o confirmar.
      </p>
      <form
        [formGroup]="formulario"
        (ngSubmit)="registar()"
        [attr.aria-busy]="aRegistar()"
        novalidate
      >
        <label for="nome">Nome</label>
        <input
          id="nome"
          formControlName="nome"
          autocomplete="name"
          [attr.aria-invalid]="invalido('nome')"
          aria-describedby="erro-nome"
        />
        <div id="erro-nome"><app-erro-formulario [erros]="erros('nome')" /></div>
        <label for="email">Email académico</label>
        <input
          id="email"
          type="email"
          formControlName="email"
          autocomplete="email"
          [attr.aria-invalid]="invalido('email')"
          aria-describedby="erro-email"
        />
        <div id="erro-email"><app-erro-formulario [erros]="erros('email')" /></div>
        <label for="password">Palavra-passe</label>
        <input
          id="password"
          type="password"
          formControlName="password"
          autocomplete="new-password"
          [attr.aria-invalid]="invalido('password')"
          aria-describedby="ajuda-password erro-password"
        />
        @if (!invalido('password')) {
          <small id="ajuda-password" class="muted">
            Pelo menos 8 caracteres, com uma letra e um dígito.
          </small>
        }
        <div id="erro-password"><app-erro-formulario [erros]="erros('password')" /></div>
        <label for="confirmacao">Confirmar palavra-passe</label>
        <input
          id="confirmacao"
          type="password"
          formControlName="confirmacao"
          autocomplete="new-password"
          [attr.aria-invalid]="invalido('confirmacao')"
          aria-describedby="erro-confirmacao"
        />
        <div id="erro-confirmacao"><app-erro-formulario [erros]="erros('confirmacao')" /></div>
        @if (erro()) {
          <p class="field-error" role="alert">{{ erro() }}</p>
        }
        <button class="primary" type="submit" [disabled]="aRegistar()">
          {{ aRegistar() ? 'A criar a conta…' : 'Criar conta' }}
        </button>
      </form>
      <p class="muted">Já tens conta? <a routerLink="/entrar">Entra na comunidade</a></p>
      <p class="muted">
        Não recebeste a ligação de confirmação?
        <a routerLink="/reenviar-confirmacao" [state]="{ email: formulario.controls.email.value }"
          >Pede uma nova</a
        >
      </p>
      <a routerLink="/">Voltar ao início</a>
    }
  </section>`,
})
export class RegistoPage {
  private readonly auth = inject(AutenticacaoApiService);
  private readonly ui = inject(NotificacaoUiService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  // Validação só para usabilidade: quem decide é a API, e o domínio do email vem da configuração dela.
  readonly formulario = inject(FormBuilder).nonNullable.group({
    nome: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)]],
    // O Validators.email já recusa endereços com mais de 254 caracteres. O campo `type="email"` tira
    // os espaços das pontas antes de o Angular ler o valor, por isso o email segue como está.
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required, Validators.minLength(8), palavraPasseForte]],
    confirmacao: ['', [Validators.required, igualA('password')]],
  });
  readonly aRegistar = signal(false);
  readonly erro = signal('');
  readonly contaCriada = signal<ContaCriada | null>(null);

  // Volta a validar a confirmação quando muda a palavra-passe, mesmo que o campo da confirmação não tenha sido alterado.
  constructor() {
    const { password, confirmacao } = this.formulario.controls;
    password.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe(() => confirmacao.updateValueAndValidity());
  }

  // Indica se o erro do campo já pode ser mostrado: o campo é inválido e já foi tocado.
  invalido(campo: Campo) {
    const controlo = this.formulario.controls[campo];
    return controlo.touched && controlo.invalid;
  }

  // Devolve a primeira mensagem de erro visível do campo, ou uma lista vazia.
  erros(campo: Campo): string[] {
    if (!this.invalido(campo)) return [];
    const [primeiro] = Object.keys(this.formulario.controls[campo].errors ?? {});
    return [MENSAGENS[campo][primeiro]];
  }

  registar() {
    if (this.aRegistar()) return;
    this.formulario.markAllAsTouched();
    if (this.formulario.invalid) {
      focarPrimeiroInvalido(this.formulario);
      return;
    }
    this.ui.limpar();
    this.erro.set('');
    this.aRegistar.set(true);
    const { nome, email, password } = this.formulario.getRawValue();
    this.auth
      .registar({ nome: nome.trim(), email, password })
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aRegistar.set(false)),
      )
      .subscribe({
        // A API responde sempre 202 com a conta gravada; o email segue em segundo plano (I112).
        next: ({ mensagem }) => this.concluir(email, mensagem),
        // 400 (email não académico) e 409 (email já registado) ficam junto do formulário.
        error: (erro: ErroApi) => this.erro.set(erro.message),
      });
  }

  /**
   * Limpa o formulário e mostra a confirmação da conta criada. O botão que tinha o foco desaparece
   * com o formulário, por isso o foco passa para o título da confirmação (RC21-03).
   */
  private concluir(email: string, mensagem: string) {
    this.formulario.reset();
    this.contaCriada.set({ email, mensagem });
    focarDepoisDeDesenhar(this.injector, 'titulo-conta-criada');
  }
}
