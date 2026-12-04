# V1 — Alterações de apresentação

Apenas o módulo `frontend-mobile/app` foi alterado: tema Compose claro/escuro, cartões, navegação inferior, campos de palavra-passe, ecrã inicial, pesquisa, viagens, perfil, mensagens, notificações, participações e estrelas. Endpoints, regras de negócio, configurações e dependências originais mantidos.

Não existe Android SDK, emulador ou cache Gradle neste ambiente. A tentativa original e a posterior de `:core:check :app:assembleDebug` falharam na resolução DNS de services.gradle.org, antes da compilação. Não há APK nem screenshots reais. Executar `gradlew.bat :core:check :app:ktlintCheck :app:lintDebug :app:testDebugUnitTest :app:verificarCoberturaApp :app:assembleDebug :app:connectedDebugAndroidTest` em Windows com JDK 21 e SDK 36. A cobertura não foi medida e os testes existentes não foram removidos.
