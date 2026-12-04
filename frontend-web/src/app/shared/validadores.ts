import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** P-08: pelo menos uma letra e um dígito. O comprimento fica para `Validators.minLength`. */
export function palavraPasseForte(controlo: AbstractControl<string>): ValidationErrors | null {
  const valor = controlo.value;
  const valida = !valor || (/\p{L}/u.test(valor) && /\p{Nd}/u.test(valor));
  return valida ? null : { palavraPasseFraca: true };
}

/** RF-F001-16: URL absoluto `http` ou `https`. O vazio fica para `Validators.required`. */
export function urlHttp(controlo: AbstractControl<string>): ValidationErrors | null {
  if (!controlo.value) return null;
  const valor = controlo.value.trim();
  // A expressão exige as duas barras: o `URL` também aceitaria «https:exemplo.pt».
  const valida = /^https?:\/\//i.test(valor) && URL.canParse(valor);
  return valida ? null : { urlHttp: true };
}

/** RF-F002-04: texto diferente do de outro campo, sem distinguir maiúsculas nem espaços nas pontas. */
export function diferenteDe(campo: string): ValidatorFn {
  return (controlo) => {
    // Só se comparam textos; um valor vazio ou que não seja texto conta como vazio.
    const normalizar = (valor: unknown) =>
      typeof valor === 'string' ? valor.trim().toLowerCase() : '';
    const valor = normalizar(controlo.value);
    return valor && valor === normalizar(controlo.parent?.get(campo)?.value)
      ? { diferente: true }
      : null;
  };
}

/** Compara com outro campo do mesmo formulário, como a confirmação da palavra-passe. */
export function igualA(campo: string): ValidatorFn {
  return (controlo) => {
    const outro: unknown = controlo.parent?.get(campo)?.value;
    return controlo.value === outro ? null : { diferente: true };
  };
}

/**
 * Identificador no formato da API (GUID). As páginas validam o `:id` da rota antes de o usar:
 * um texto arbitrário nunca existe e o ApiClient recusaria o caminho.
 */
export const GUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
