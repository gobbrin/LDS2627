import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** RNF-FIA-04: a interface usa a hora de Portugal continental, seja qual for o fuso do browser. */
const FUSO_PORTUGAL = 'Europe/Lisbon';

const FORMATO_PARTIDA = new Intl.DateTimeFormat('pt-PT', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: FUSO_PORTUGAL,
});

const FORMATO_PARTES = new Intl.DateTimeFormat('en-CA', {
  timeZone: FUSO_PORTUGAL,
  hourCycle: 'h23',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
});

/** Ano, mês, dia, hora e minuto (texto com dois dígitos) de um instante, na hora de Portugal. */
function partesEmPortugal(instante: number) {
  const partes: Record<string, string> = {};
  for (const parte of FORMATO_PARTES.formatToParts(instante)) partes[parte.type] = parte.value;
  return partes as Record<'year' | 'month' | 'day' | 'hour' | 'minute', string>;
}

/**
 * Converte a data e a hora escritas em hora de Portugal continental para UTC com Z (RNF-FIA-04).
 * Recebe: data `AAAA-MM-DD` e hora `HH:mm`. Devolve: o instante em ISO 8601 com `Z`.
 * Portugal está em UTC+1 (verão) ou UTC+0 (inverno): experimenta as duas e fica com a que,
 * convertida de volta, dá a mesma data e hora. Na hora repetida de outubro ganha a primeira
 * (UTC+1); na hora que não existe em março nenhuma serve e usa-se UTC+0 (a hora avança).
 */
export function paraPartidaUtc(data: string, hora: string): string {
  const relogio = Date.parse(`${data}T${hora}Z`);
  for (const desvioEmMinutos of [60, 0]) {
    const instante = new Date(relogio - desvioEmMinutos * 60_000).toISOString();
    const campos = paraCamposPortugal(instante);
    if (campos.data === data && campos.hora === hora) return instante;
  }
  return new Date(relogio).toISOString();
}

/** Valores dos campos `date` e `time`, na hora de Portugal, para uma partida devolvida pela API. */
export function paraCamposPortugal(partidaEm: string): { data: string; hora: string } {
  const { year, month, day, hour, minute } = partesEmPortugal(Date.parse(partidaEm));
  return { data: `${year}-${month}-${day}`, hora: `${hour}:${minute}` };
}

/** Data e hora de uma partida (UTC da API) em hora de Portugal, por exemplo «20/11/2026, 14:30». */
export function formatarPartida(partidaEm: string): string {
  return FORMATO_PARTIDA.format(new Date(partidaEm));
}

const FORMATO_DIA = new Intl.DateTimeFormat('pt-PT', {
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  timeZone: FUSO_PORTUGAL,
});

/**
 * Dia de uma partida por extenso, em hora de Portugal, para o cabeçalho de cada dia da pesquisa.
 * Recebe: instante UTC da API. Devolve: por exemplo «Segunda-feira, 30 de novembro» (o `Intl`
 * escreve o dia da semana em minúscula; aqui passa a maiúscula por ser o início do cabeçalho).
 */
export function formatarDia(partidaEm: string): string {
  const texto = FORMATO_DIA.format(new Date(partidaEm));
  return texto.charAt(0).toUpperCase() + texto.slice(1);
}

/** Só a hora de uma partida, em hora de Portugal, por exemplo «07:40» (linhas da pesquisa). */
export function formatarHora(partidaEm: string): string {
  return paraCamposPortugal(partidaEm).hora;
}

/** Distância com uma casa decimal e vírgula, por exemplo «54,0 km». */
export function formatarDistancia(distanciaKm: number): string {
  const numero = distanciaKm.toLocaleString('pt-PT', {
    maximumFractionDigits: 1,
    minimumFractionDigits: 1,
  });
  return `${numero} km`;
}

/** Duração em horas e minutos, por exemplo «48 min» ou «1 h 15 min». */
export function formatarDuracao(duracaoMinutos: number): string {
  const horas = Math.floor(duracaoMinutos / 60);
  const minutos = duracaoMinutos % 60;
  return horas ? `${horas} h ${minutos} min` : `${minutos} min`;
}

/**
 * Texto curto da rota calculada, por exemplo «54,0 km · cerca de 48 min»; vazio se a API ainda
 * não tiver distância nem duração.
 */
export function formatarRota(distanciaKm: number | null, duracaoMinutos: number | null): string {
  const partes: string[] = [];
  if (distanciaKm !== null) partes.push(formatarDistancia(distanciaKm));
  if (duracaoMinutos !== null) partes.push(`cerca de ${formatarDuracao(duracaoMinutos)}`);
  return partes.join(' · ');
}

/** Pontos adicionais da rota (RF-F003-03): «1 ponto adicional» ou «N pontos adicionais». */
export function textoPontosAdicionais(pontos: number): string {
  return pontos === 1 ? '1 ponto adicional' : `${pontos} pontos adicionais`;
}

/**
 * Lugares disponíveis (RF-F002-13, RC23-22): «1 lugar disponível» ou «N lugares disponíveis».
 * Com o total oferecido (as minhas viagens), «N de T …», e o singular ou o plural segue o
 * total (desenho A, decisão 4): «1 de 1 lugar disponível», «0 de 1 lugar disponível»,
 * «1 de 3 lugares disponíveis».
 */
export function textoLugaresDisponiveis(lugares: number, oferecidos?: number): string {
  if (oferecidos === undefined) {
    return lugares === 1 ? '1 lugar disponível' : `${lugares} lugares disponíveis`;
  }
  const palavras = oferecidos === 1 ? 'lugar disponível' : 'lugares disponíveis';
  return `${lugares} de ${oferecidos} ${palavras}`;
}

/** RF-F002-02, para o campo da hora. Os campos por preencher ficam para `Validators.required`. */
export function partidaFutura(campoData: string): ValidatorFn {
  return (controlo: AbstractControl<string>): ValidationErrors | null => {
    const data: unknown = controlo.parent?.get(campoData)?.value;
    // A data do formulário é texto («2026-12-01»); outro valor fica, como o vazio, para o required.
    if (typeof data !== 'string' || !data || !controlo.value) return null;
    return Date.parse(paraPartidaUtc(data, controlo.value)) > Date.now() ? null : { passada: true };
  };
}
