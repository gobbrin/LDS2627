import { ImpactoSimulado } from '../../shared/models/participacao';

/**
 * Texto com a distância e a duração atuais, com o pedido e a diferença (RF-F004-09, RF-F004-22,
 * RF-F008-06: impacto do pedido antes de decidir ou de enviar).
 * Recebe: o impacto devolvido por uma das simulações. Devolve: uma frase para o ecrã.
 * Quilómetros com uma casa decimal e minutos arredondados, como no resto da interface.
 */
export function resumoImpacto(s: ImpactoSimulado): string {
  const km = (valor: number) =>
    valor.toLocaleString('pt-PT', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
  const min = (valor: number) => Math.round(valor);
  return (
    `Atual: ${km(s.distanciaOriginalKm)} km, ${min(s.duracaoOriginalMinutos)} min. ` +
    `Com o pedido: ${km(s.distanciaSimuladaKm)} km, ${min(s.duracaoSimuladaMinutos)} min. ` +
    `Diferença: ${km(s.desvioDistanciaKm)} km, ${min(s.desvioDuracaoMinutos)} min.`
  );
}
