namespace CampusCarpool.Application.Historico;

/// <summary>Viagem no histórico, como condutor ou como passageiro.</summary>
/// <param name="Id">Identificador da viagem.</param>
/// <param name="Origem">Origem da viagem.</param>
/// <param name="Destino">Destino da viagem.</param>
/// <param name="PartidaEm">Data e hora de partida.</param>
/// <param name="Estado">Estado da viagem (<c>Ativa</c>, <c>Indisponibilizada</c>, <c>Concluida</c>).</param>
/// <param name="LugaresOferecidos">Lugares oferecidos; só preenchido nas viagens como condutor.</param>
/// <param name="ParticipacaoId">Participação do utilizador; só nas viagens como passageiro.</param>
/// <param name="EstadoParticipacao">Estado dessa participação; só nas viagens como passageiro.</param>
public sealed record ViagemHistorico(
    Guid Id,
    string Origem,
    string Destino,
    DateTime PartidaEm,
    string Estado,
    int? LugaresOferecidos,
    Guid? ParticipacaoId,
    string? EstadoParticipacao
);

/// <summary>Pedido de participação no histórico (efetuado pelo utilizador ou recebido como condutor, RF-F009-04).</summary>
/// <param name="Id">Identificador da participação.</param>
/// <param name="ViagemId">Viagem pedida.</param>
/// <param name="Origem">Origem da viagem.</param>
/// <param name="Destino">Destino da viagem.</param>
/// <param name="PartidaEm">Partida da viagem (só informação).</param>
/// <param name="CriadoEm">Data do pedido; a lista ordena-se por ela, da mais recente para a mais antiga (RF-F009-06).</param>
/// <param name="Estado">Estado do pedido (nome de <c>EstadoParticipacao</c>).</param>
/// <param name="PontoRecolha">Recolha proposta pelo passageiro; <c>null</c> se ficou a origem da viagem (AD-003 §6).</param>
/// <param name="PontoDestino">Destino proposto pelo passageiro; <c>null</c> se ficou o destino da viagem.</param>
public sealed record PedidoHistorico(
    Guid Id,
    Guid ViagemId,
    string Origem,
    string Destino,
    DateTime PartidaEm,
    DateTime CriadoEm,
    string Estado,
    string? PontoRecolha,
    string? PontoDestino
);

/// <summary>Notificação no histórico (RF-F009-05).</summary>
/// <param name="Id">Identificador.</param>
/// <param name="ViagemId">Viagem relacionada, se existir.</param>
/// <param name="RemetenteId">Quem enviou a mensagem, só em <c>NovaMensagem</c>; <c>null</c> nos outros tipos (DEF-BE-053).</param>
/// <param name="Tipo">Nome do <c>TipoNotificacao</c>.</param>
/// <param name="Titulo">Título.</param>
/// <param name="Conteudo">Texto.</param>
/// <param name="CriadaEm">Data de criação.</param>
/// <param name="LidaEm">Data de leitura, ou <c>null</c>.</param>
public sealed record NotificacaoHistorico(
    Guid Id,
    Guid? ViagemId,
    Guid? RemetenteId,
    string Tipo,
    string Titulo,
    string Conteudo,
    DateTime CriadaEm,
    DateTime? LidaEm
);

/// <summary>Aviso do condutor no histórico (RF-F009-05).</summary>
/// <param name="Id">Identificador.</param>
/// <param name="ViagemId">Viagem do aviso.</param>
/// <param name="Conteudo">Texto do aviso.</param>
/// <param name="CriadoEm">Data de envio.</param>
public sealed record AvisoHistorico(
    Guid Id,
    Guid ViagemId,
    string Conteudo,
    DateTime CriadoEm
);

/// <summary>Número de elementos de cada lista do histórico, sem paginação (para o cliente saber quantas páginas há).</summary>
public sealed record TotaisHistorico(
    int ViagensComoCondutor,
    int ViagensComoPassageiro,
    int PedidosEfetuados,
    int PedidosRecebidos,
    int Notificacoes,
    int Avisos
);

/// <summary>Uma página do histórico, devolvida por <c>GET /api/v1/historico?pagina=&amp;tamanho=</c> (D-4).</summary>
/// <remarks>
/// A mesma página e o mesmo tamanho aplicam-se a cada uma das seis listas: a página 2 traz os elementos 21 a 40 de
/// cada lista (com o tamanho 20). <c>Totais</c> diz quantos elementos tem cada lista inteira.
/// </remarks>
/// <param name="Pagina">Página devolvida, a contar de 1.</param>
/// <param name="Tamanho">Elementos por página, em cada lista.</param>
/// <param name="Totais">Total de elementos de cada lista.</param>
/// <param name="ViagensComoCondutor">
/// Viagens criadas pelo utilizador, em qualquer estado, incluindo as ativas futuras (RF-F009-02).
/// </param>
/// <param name="ViagensComoPassageiro">
/// Viagens, em qualquer estado, em que o utilizador chegou a ser aceite (<c>AceiteEm</c> preenchido), mesmo que a
/// participação tenha sido cancelada depois, por ele ou pela indisponibilização (RF-F009-03, RF-F009-08, D-029).
/// </param>
/// <param name="PedidosEfetuados">Todos os pedidos feitos pelo utilizador, do mais recente para o mais antigo.</param>
/// <param name="PedidosRecebidos">Todos os pedidos recebidos nas viagens do utilizador.</param>
/// <param name="Notificacoes">Notificações recebidas, das mais recentes para as mais antigas.</param>
/// <param name="Avisos">
/// Avisos das viagens em que o utilizador é condutor ou chegou a ser aceite como passageiro, mesmo que tenha cancelado
/// depois (RF-F009-05, DEF-BE-024).
/// </param>
public sealed record HistoricoResultado(
    int Pagina,
    int Tamanho,
    TotaisHistorico Totais,
    IReadOnlyList<ViagemHistorico> ViagensComoCondutor,
    IReadOnlyList<ViagemHistorico> ViagensComoPassageiro,
    IReadOnlyList<PedidoHistorico> PedidosEfetuados,
    IReadOnlyList<PedidoHistorico> PedidosRecebidos,
    IReadOnlyList<NotificacaoHistorico> Notificacoes,
    IReadOnlyList<AvisoHistorico> Avisos
);
