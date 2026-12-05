import { Component, input } from '@angular/core';

/**
 * Origem e destino de uma viagem numa linha vertical com dois nós: a origem em cima (nó vazio)
 * e o destino em baixo (nó cheio). Usada nas listas de viagens (desenho A).
 * Recebe: `origem` e `destino` (texto). A linha e os nós são só decorativos (`aria-hidden`);
 * para o leitor de ecrã há um texto escondido, «Origem: Porto, destino: Braga», que substitui
 * a seta que se usava antes. O espaço antes de «Origem» separa-a do texto que vier antes (por
 * exemplo a hora, na mesma ligação).
 */
@Component({
  selector: 'app-linha-viagem',
  host: { class: 'linha-viagem' },
  template: `<span class="linha-nos" aria-hidden="true"
      ><span class="no-origem"></span><span class="no-destino"></span></span
    ><span class="linha-locais"
      ><span><span class="so-leitor"> Origem: </span>{{ origem() }}</span
      ><span><span class="so-leitor">, destino: </span>{{ destino() }}</span></span
    >`,
})
export class LinhaViagemComponent {
  readonly origem = input.required<string>();
  readonly destino = input.required<string>();
}
