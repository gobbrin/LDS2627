import { Component, input } from '@angular/core';

/**
 * Lista dos erros de um campo de formulário, mostrada por baixo dele.
 * Recebe os textos dos erros (vazio esconde a lista). Não é um alerta (RC28-05): ao submeter com
 * erros, o foco vai para o primeiro campo inválido e o leitor de ecrã lê este erro com o campo,
 * pelo `aria-describedby`. Com um alerta por campo, um formulário vazio lançava vários alertas
 * ao mesmo tempo, sobrepostos à leitura do campo.
 */
@Component({
  selector: 'app-erro-formulario',
  template: `@if (erros().length) {
    <ul class="field-error">
      @for (erro of erros(); track $index) {
        <li>{{ erro }}</li>
      }
    </ul>
  }`,
})
export class ErroFormularioComponent {
  readonly erros = input<string[]>([]);
}
