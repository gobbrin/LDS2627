# Configuração de push — I083

1. Criar/usar a aplicação Android `pt.ipca.g15.campuscarpool` no projeto Firebase autorizado do grupo.
2. Gerar recursos Android `google_app_id`, `gcm_defaultSenderId`, `google_api_key` e `project_id` a partir do google-services.json desse projeto (ou aplicar o plugin oficial Google Services). Não incluir contas de serviço nem chaves privadas no frontend.
3. Configurar o mesmo projeto no backend. Só PedidoRecebido/PedidoAceite/PedidoRejeitado são elegíveis.
4. No dispositivo, iniciar sessão: a aplicação pede logo a permissão de notificações (Android 13+) e, se for dada, ativa o push e regista o token (RC26-D2). O botão «Ativar push de pedidos», em Notificações, volta a pedir a quem recusou; «Desativar push» retira o token. Testar permissão negada/revogada, logout, expiração, troca de conta, renovação do token e aplicação em segundo plano.
5. O backend envia `notification` + `data` (decisão RC26-D1, de 26/11: manter). Em segundo plano o Android apresenta o bloco `notification` diretamente, fora do filtro `onMessageReceived`: **não verifica a sessão local nem o consentimento**; o filtro é o registo do token no backend (o logout e «Desativar push» retiram-no). O canal é o próprio da aplicação, «Pedidos de participação» (`pedidos`), criado no arranque e indicado no manifesto (`com.google.firebase.messaging.default_notification_channel_id`), e não o canal de recurso do FCM. Verificar no telemóvel: app em segundo plano, canal «Pedidos de participação» nas definições, texto do servidor. Não aprovar este critério sem teste real.

Firebase não configurado: a caixa HTTP e o SignalR mantêm-se utilizáveis; push não se considera validado. Sem configuração ou dispositivo não existem evidências FCM neste pacote.

Fontes técnicas: https://firebase.google.com/docs/cloud-messaging/android/receive-messages e https://learn.microsoft.com/aspnet/core/signalr/java-client
