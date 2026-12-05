import { CondutorPublico } from './models/viagem';

/**
 * Média das avaliações com uma casa decimal, em português de Portugal (por exemplo «4,5»).
 * É o único formato da média no web (RC27-C1): usam-no a pesquisa, o detalhe e o perfil.
 */
export function mediaComUmaCasa(media: number): string {
  return media.toLocaleString('pt-PT', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
}

/** Média do condutor com uma casa decimal, ou o aviso de que ainda não foi avaliado. */
export function textoClassificacao(condutor: CondutorPublico | null): string {
  const media = condutor?.classificacaoMedia;
  if (media === null || media === undefined) return 'Sem avaliações';
  return `Classificação ${mediaComUmaCasa(media)}`;
}
