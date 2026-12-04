using CampusCarpool.Domain.Entities;
using CampusCarpool.Tests.Integration;

namespace AnfitriaoTestes;

/// <summary>
/// Operações auxiliares da especificação dos testes de sistema (§4.4) que mexem diretamente na base de
/// dados de teste. Preparam o estado; não são passos do utilizador nem existem na API pública.
/// </summary>
public static class OperacoesAuxiliares
{
    /// <summary>
    /// Recua a validade de todas as ligações de confirmação de uma conta. Com 25 horas, a ligação
    /// expira (AUX-03); com 2 minutos, a API volta a aceitar um reenvio (AUX-04, um por minuto).
    /// </summary>
    /// <param name="app">A API de teste.</param>
    /// <param name="email">Email da conta.</param>
    /// <param name="quanto">Tempo a recuar.</param>
    /// <returns>Número de ligações alteradas (0 se a conta não existir).</returns>
    public static int RecuarLigacoes(AplicacaoReal app, string email, TimeSpan quanto) =>
        app.NaBaseDeDados(db =>
        {
            string normalizado = email.Trim().ToLowerInvariant();
            Utilizador? utilizador = db.Utilizadores.SingleOrDefault(u => u.Email == normalizado);
            if (utilizador is null) return 0;

            List<ConfirmacaoConta> ligacoes = db.ConfirmacoesConta.Where(c => c.UtilizadorId == utilizador.Id).ToList();
            foreach (ConfirmacaoConta ligacao in ligacoes)
                ligacao.ExpiraEm -= quanto;

            db.SaveChanges();
            return ligacoes.Count;
        });

    /// <summary>
    /// AUX-14: lê o identificador de uma conta pelo email, mesmo por confirmar. Serve ST-WEB-F005-03, caso A: a conta
    /// por confirmar não inicia sessão nem tem perfil público, por isso o teste não tem outra forma de o saber.
    /// </summary>
    /// <param name="app">A API de teste.</param>
    /// <param name="email">Email da conta.</param>
    /// <returns>O identificador, ou <c>null</c> se a conta não existir.</returns>
    public static Guid? IdDaConta(AplicacaoReal app, string email) =>
        app.NaBaseDeDados(db =>
        {
            string normalizado = email.Trim().ToLowerInvariant();
            return db.Utilizadores.Where(u => u.Email == normalizado).Select(u => (Guid?)u.Id).SingleOrDefault();
        });

    /// <summary>
    /// Põe a partida da viagem uma hora antes de agora (AUX-06). A viagem continua no estado em que estava;
    /// a hora de partida não tem método público na entidade, por isso muda-se pelo EF.
    /// </summary>
    /// <param name="app">A API de teste.</param>
    /// <param name="viagemId">Viagem a alterar.</param>
    /// <returns>Falso se a viagem não existir.</returns>
    public static bool RecuarPartida(AplicacaoReal app, Guid viagemId) =>
        app.NaBaseDeDados(db =>
        {
            Viagem? viagem = db.Viagens.Find(viagemId);
            if (viagem is null) return false;

            db.Entry(viagem).Property(v => v.PartidaEm).CurrentValue = DateTime.UtcNow.AddHours(-1);
            db.SaveChanges();
            return true;
        });
}
