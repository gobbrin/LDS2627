import { Pipe, PipeTransform } from '@angular/core';
import { formatarPartida } from './datas';

/**
 * Mostra uma data da API (UTC com `Z`) na hora de Portugal, por exemplo «20/11/2026, 14:30».
 * Um valor vazio dá texto vazio.
 */
@Pipe({ name: 'dataPortugal' })
export class DataPortugalPipe implements PipeTransform {
  transform(valor: string | null | undefined): string {
    return valor ? formatarPartida(valor) : '';
  }
}
