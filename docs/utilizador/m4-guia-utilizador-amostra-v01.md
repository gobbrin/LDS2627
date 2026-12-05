# Guia de utilizador da gestão de viagens

**Projeto:** Campus Carpool — Grupo G15  
**Milestone / Sprint:** m4 / S10  
**Issue:** [I106](https://github.com/gobbrin/LDS2627/issues/81)  
**Executor:** Cristiana Gabriela Oliveira Macedo  
**Revisor:** Gil Gabriel da Cunha Leão  
**Auditor:** Joana Francisca Pacheco Rodrigues

## 1. Antes de começar

Este guia explica como um condutor pode criar, consultar, alterar e indisponibilizar uma viagem no CampusCarpool.

Para realizar estas operações, é necessário ter uma conta académica confirmada e iniciar sessão na aplicação.

As operações de gestão descritas neste guia destinam-se ao condutor responsável pela viagem.


## 2. Consultar as minhas viagens

Depois de iniciar sessão, aceder à área **As tuas viagens** e consultar a lista de viagens ativas do condutor.

Cada viagem apresenta:

- Origem e destino;
- Data e hora de partida;
- Número de lugares disponíveis e número total de lugares oferecidos;
- Estado da viagem.

Para consultar ou gerir uma viagem específica, selecionar **Gerir viagem**.

Se ainda não existirem viagens ativas, a aplicação apresenta a mensagem ***Ainda não tens viagens ativas***. Nesse caso, pode iniciar-se o processo de criação através da opção **Criar viagem**.

Se ocorrer uma falha no carregamento, verificar a ligação à Internet e selecionar **Tentar novamente**, quando essa opção estiver disponível.


## 3. Criar uma viagem

Selecionar **Criar viagem** e preencher os seguintes campos:

| Campo | Como preencher | Exemplo |
|---|---|---|
| Origem | Local de partida | Felgueiras |
| Destino | Local de chegada, diferente da origem | Porto |
| Data | Data futura da viagem | Uma data posterior ao dia da demonstração |
| Hora | Hora prevista de partida | 09:30 |
| Lugares oferecidos | Número inteiro de lugares disponíveis, entre 1 e 8 | 3 |

Antes de submeter, confirmar que:

- A origem e o destino são diferentes;
- A data e a hora correspondem a uma partida futura;
- O número de lugares está entre 1 e 8;
- Todos os campos obrigatórios estão preenchidos.  

Depois de rever os dados, selecionar **Criar viagem** e aguardar a resposta da aplicação.

Quando a criação for concluída, confirmar que a viagem aparece na lista de viagens ativas e verificar os dados apresentados.

Se surgir uma mensagem de validação junto de um campo, corrigir o valor indicado antes de voltar a submeter.

A opção **Cancelar** permite regressar à lista sem guardar a nova viagem.

Evitar submeter repetidamente enquanto a operação anterior ainda está a ser processada.


## 4. Alterar uma viagem

Na lista de viagens ativas, selecionar **Gerir viagem** na viagem pretendida.

A página de gestão apresenta:

- Estado da viagem;
- Percurso;
- Data e hora de partida;
- Lugares disponíveis e, quando possível, total de lugares oferecidos.

Se a viagem estiver ativa e ainda não tiver chegado à hora de partida, é apresentada a secção **Alterar dados**.

Corrigir os campos pretendidos e selecionar **Guardar alterações**.

Antes de guardar, verificar os dados introduzidos. O número de lugares oferecidos não pode ser inferior ao número de lugares já ocupados por passageiros.

Após a gravação, confirmar os valores atualizados apresentados pela aplicação.

Uma viagem que já não pode ser alterada apresenta a indicação ***Esta viagem já não pode ser alterada*** e não disponibiliza o formulário de edição.

Se a viagem tiver sido alterada entretanto ou ocorrer um conflito, voltar a consultar os dados apresentados e confirmar o estado atual antes de repetir a operação.


## 5. Indisponibilizar uma viagem

Na página **Gerir viagem**, selecionar **Indisponibilizar**.

A aplicação apresenta uma mensagem de confirmação que informa que:

- Os pedidos pendentes serão cancelados;
- As participações aceites serão canceladas;
- O registo da viagem será preservado;
- A viagem deixará de poder ser alterada.

Se pretender continuar, selecionar **Sim, indisponibilizar**.

Se não pretender executar a operação, selecionar **Não** para manter a viagem.

Depois de confirmar, aguardar a resposta da aplicação e verificar o estado atualizado da viagem.

Se ocorrer um erro, consultar a mensagem apresentada e confirmar o estado atual antes de tentar novamente.

Esta opção apenas está disponível enquanto a viagem se encontra ativa.


## 6. Utilização no Android

Na aplicação Android, as operações de criação e gestão de viagens também estão disponíveis.

Depois de iniciar sessão, aceder à área de viagens e selecionar a operação pretendida.

Na criação ou alteração de uma viagem, preencher:

- Origem;
- Destino;
- Data;
- Hora;
- Lugares oferecidos.

Os campos de data e hora podem ser preenchidos através dos respetivos seletores disponibilizados pela aplicação.

Na gestão de uma viagem, consultar o resumo apresentado e, quando a viagem for elegível para alteração, utilizar o formulário para modificar os dados.

Para indisponibilizar uma viagem, selecionar a opção correspondente e confirmar a operação através de **Sim, indisponibilizar**. Para desistir, selecionar **Não**.

Após cada operação, consultar a mensagem apresentada e verificar o resultado na aplicação.

É necessária uma ligação à rede para comunicar com o serviço. Se ocorrer uma falha de comunicação, verificar a conectividade e consultar novamente os dados antes de repetir a operação.


## 7. Problemas frequentes

| Situação | Ação do utilizador |
|---|---|
| Sessão terminada | Iniciar sessão novamente |
| Campo obrigatório em falta | Preencher o campo assinalado |
| Origem e destino iguais | Introduzir locais diferentes |
| Data ou hora no passado | Selecionar uma data e hora futuras |
| Número de lugares inválido | Indicar um número inteiro entre 1 e 8 |
| Lugares oferecidos inferiores aos já ocupados | Manter uma capacidade igual ou superior ao número de lugares ocupados |
| Não é possível alterar a viagem | Confirmar o estado e a hora de partida |
| Erro de rede | Verificar a ligação e consultar novamente a viagem antes de repetir a operação |
| Erro ao indisponibilizar | Consultar a mensagem apresentada e confirmar o estado atual da viagem |

