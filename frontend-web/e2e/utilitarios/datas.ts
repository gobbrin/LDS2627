/**
 * Datas e números como a interface os mostra (hora de Portugal, RNF-FIA-04), calculados aqui de forma
 * independente do código da aplicação, para os testes compararem o ecrã com o valor da API.
 */

const FUSO = 'Europe/Lisbon';

/** Partes de um instante na hora de Portugal: ano, mês, dia, hora e minuto com dois dígitos. */
function partesEmPortugal(instante: string | number) {
  const formato = new Intl.DateTimeFormat('en-CA', {
    timeZone: FUSO,
    hourCycle: 'h23',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  });
  const partes: Record<string, string> = {};
  for (const parte of formato.formatToParts(new Date(instante))) partes[parte.type] = parte.value;
  return partes;
}

/** Data `AAAA-MM-DD` em Portugal (o valor de um campo `type="date"`). */
export function dataEmPortugal(instante: string | number): string {
  const p = partesEmPortugal(instante);
  return `${p['year']}-${p['month']}-${p['day']}`;
}

/** Hora `HH:mm` em Portugal (o valor de um campo `type="time"`). */
export function horaEmPortugal(instante: string | number): string {
  const p = partesEmPortugal(instante);
  return `${p['hour']}:${p['minute']}`;
}

/**
 * Instante UTC (`…Z`) de uma data e hora escritas em Portugal. Portugal está em UTC+1 ou UTC+0:
 * experimenta as duas e fica com a que dá a mesma data e hora em Portugal.
 */
export function instanteEmPortugal(data: string, hora: string): string {
  const relogio = Date.parse(`${data}T${hora}:00Z`);
  for (const desvioEmMinutos of [60, 0]) {
    const instante = new Date(relogio - desvioEmMinutos * 60_000).toISOString();
    if (dataEmPortugal(instante) === data && horaEmPortugal(instante) === hora) return instante;
  }
  return new Date(relogio).toISOString();
}

/** Data `AAAA-MM-DD` em Portugal daqui a `dias` dias. */
export function dataDaquiADias(dias: number): string {
  return dataEmPortugal(Date.now() + dias * 24 * 60 * 60 * 1000);
}

/** Partida como a gestão e o detalhe a mostram, por exemplo «3/12/2026, 10:00» (pt-PT, médio). */
export function partidaComoNaPagina(instante: string): string {
  return new Intl.DateTimeFormat('pt-PT', {
    dateStyle: 'medium',
    timeStyle: 'short',
    timeZone: FUSO,
  }).format(new Date(instante));
}

/** Dia por extenso, com maiúscula, como no cabeçalho da pesquisa («Quinta-feira, 3 de dezembro»). */
export function diaPorExtenso(instante: string): string {
  const texto = new Intl.DateTimeFormat('pt-PT', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    timeZone: FUSO,
  }).format(new Date(instante));
  return texto.charAt(0).toUpperCase() + texto.slice(1);
}

/** Distância com uma casa decimal e vírgula, por exemplo «2,0 km». */
export function distancia(km: number): string {
  return `${km.toLocaleString('pt-PT', { minimumFractionDigits: 1, maximumFractionDigits: 1 })} km`;
}

/** Duração em horas e minutos, por exemplo «48 min» ou «2 h 0 min». */
export function duracao(minutos: number): string {
  const horas = Math.floor(minutos / 60);
  return horas ? `${horas} h ${minutos % 60} min` : `${minutos} min`;
}
