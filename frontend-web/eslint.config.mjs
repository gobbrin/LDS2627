import eslint from '@eslint/js';
import tseslint from 'typescript-eslint';
import angular from 'angular-eslint';
export default tseslint.config(
  // Testes de sistema (I087): resultados e compilação do anfitrião .NET não são código a analisar.
  { ignores: ['e2e/resultados/**', 'e2e/anfitriao/bin/**', 'e2e/anfitriao/obj/**'] },
  {
    files: ['**/*.ts'],
    extends: [
      eslint.configs.recommended,
      ...tseslint.configs.recommended,
      ...angular.configs.tsRecommended,
    ],
    processor: angular.processInlineTemplates,
  },
  {
    // Código da aplicação (I089): regras recomendadas com informação de tipos (apanham `any`
    // por verificar, promessas esquecidas e conversões para texto erradas) e os limites da regra
    // de simplicidade do código que a defesa pede.
    // Os testes ficam só com as regras de cima: usam de propósito objetos parciais e espiões
    // do Jasmine, que estas regras marcariam sem haver defeito (relatório de análise estática).
    files: ['src/**/*.ts'],
    ignores: ['src/**/*.spec.ts', 'src/testing/**'],
    extends: [...tseslint.configs.recommendedTypeChecked],
    languageOptions: {
      parserOptions: { projectService: true, tsconfigRootDir: import.meta.dirname },
    },
    rules: {
      // `Validators.required` e `Validators.email` são métodos estáticos que não usam `this`;
      // passá-los sem os chamar é o uso normal nos formulários do Angular.
      '@typescript-eslint/unbound-method': ['error', { ignoreStatic: true }],
      complexity: ['error', 10],
      'max-depth': ['error', 3],
      'max-params': ['error', 4],
      'max-lines-per-function': ['error', { max: 60, skipBlankLines: true, skipComments: true }],
      'max-lines': ['error', { max: 400, skipBlankLines: true, skipComments: true }],
    },
  },
  {
    files: ['**/*.html'],
    extends: [...angular.configs.templateRecommended, ...angular.configs.templateAccessibility],
  },
);
