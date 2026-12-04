import { afterNextRender, Injector } from '@angular/core';
import { FormGroup } from '@angular/forms';

/** Devolve o foco a um elemento quando o controlo que o tinha desaparece do ecrã. */
export function focarDepoisDeDesenhar(injector: Injector, id: string) {
  afterNextRender(() => document.getElementById(id)?.focus(), { injector });
}

/**
 * Leva o foco ao primeiro campo inválido de um formulário submetido com erros (RNF-USA-02): quem
 * usa o teclado ou um leitor de ecrã chega logo ao campo a corrigir e ouve o erro dele.
 * Recebe o formulário; os campos têm de ter como `id` o nome do controlo (por exemplo `email`).
 * A ordem é a dos controlos no formulário, que é a ordem em que aparecem no ecrã.
 */
export function focarPrimeiroInvalido(formulario: FormGroup) {
  const nome = Object.keys(formulario.controls).find((campo) => formulario.controls[campo].invalid);
  if (nome) document.getElementById(nome)?.focus();
}
