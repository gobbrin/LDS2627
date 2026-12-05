import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Observable, Subject } from 'rxjs';
import { PedidoEstado } from './pedido-estado';

/** Página mínima só para o teste: expõe `executarAcao`, que é protegido. */
@Component({ selector: 'app-pagina-teste', template: '' })
class PaginaTeste extends PedidoEstado {
  acao(pedido: Observable<string>, sucesso: (resposta: string) => void) {
    this.executarAcao(pedido, sucesso);
  }
}

describe('PedidoEstado.executarAcao', () => {
  it('ignora um segundo clique enquanto o primeiro pedido está em curso e limpa o aviso anterior', () => {
    const pagina = TestBed.createComponent(PaginaTeste).componentInstance;
    pagina.aviso.set('Pedido enviado.');
    const primeiro = new Subject<string>();
    let pedidosFeitos = 0;
    const segundo = new Observable<string>(() => {
      pedidosFeitos++;
    });
    const respostas: string[] = [];

    pagina.acao(primeiro, (r) => respostas.push(r));
    // O aviso anterior desaparece logo ao começar a ação.
    expect(pagina.aviso()).toBe('');
    expect(pagina.ocupado()).toBeTrue();

    // Segundo clique com o primeiro pedido por responder: não chega a fazer o pedido.
    pagina.acao(segundo, (r) => respostas.push(r));
    expect(pedidosFeitos).toBe(0);

    primeiro.next('ok');
    primeiro.complete();
    expect(respostas).toEqual(['ok']);
    expect(pagina.ocupado()).toBeFalse();
  });
});
