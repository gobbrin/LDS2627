import { Pipe, PipeTransform, DestroyRef, Directive, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, finalize } from 'rxjs';
@Directive()
export abstract class PedidoEstado {
  readonly ocupado = signal(false);
  readonly erro = signal('');
  readonly aviso = signal('');
  protected readonly destruir = inject(DestroyRef);
  executar<T>(origem: Observable<T>, sucesso: (valor: T) => void) {
    if (this.ocupado()) return;
    this.ocupado.set(true);
    this.erro.set('');
    this.aviso.set('');
    origem
      .pipe(
        takeUntilDestroyed(this.destruir),
        finalize(() => this.ocupado.set(false)),
      )
      .subscribe({
        next: sucesso,
        error: (e: unknown) =>
          this.erro.set(
            e instanceof Error ? e.message : 'Não foi possível concluir. Tenta novamente.',
          ),
      });
  }
}

@Pipe({ name: 'dataPortugal' })
export class DataPortugalPipe implements PipeTransform {
  transform(valor: string | null | undefined): string {
    if (!valor) return '';
    const data = new Date(valor);
    if (!Number.isFinite(data.getTime())) return 'Data indisponível';
    return new Intl.DateTimeFormat('pt-PT', {
      timeZone: 'Europe/Lisbon',
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    }).format(data);
  }
}
