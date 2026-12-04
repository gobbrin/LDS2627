using System.Runtime.CompilerServices;
using Microsoft.Data.SqlClient;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Xunit;

namespace CampusCarpool.Tests;

/// <summary>Escolhe a base de dados dos testes: SQLite em memória por omissão, ou SQL Server real com as migrations.</summary>
/// <remarks>
/// Com <c>CAMPUSCARPOOL_TESTES_BD=SqlServer</c> e <c>CAMPUSCARPOOL_TESTES_SQLSERVER</c> definidas, toda a suite corre em
/// SQL Server. Cada <see cref="SqliteConnection"/> de uma fixture passa a identificar uma BD com nome único, com o
/// esquema das migrations, apagada quando a ligação é fechada. Os testes não mudam: só chamam
/// <see cref="UseBaseDeTeste(DbContextOptionsBuilder, SqliteConnection)"/> e <see cref="CriarEsquemaDeTeste"/>.
/// </remarks>
public static class BaseDeDadosDeTeste
{
    public const string VariavelModo = "CAMPUSCARPOOL_TESTES_BD";

    private static readonly ConditionalWeakTable<SqliteConnection, string> Bases = [];

    // Em SQL Server, dois CREATE DATABASE ao mesmo tempo podem falhar no bloqueio da base model.
    private static readonly Lock CriacaoDeBases = new();

    /// <summary>Indica se a suite está a correr em SQL Server.</summary>
    public static bool EmSqlServer { get; } =
        string.Equals(Environment.GetEnvironmentVariable(VariavelModo), "SqlServer", StringComparison.OrdinalIgnoreCase)
        && !string.IsNullOrWhiteSpace(Integration.SqlServerFactAttribute.ObterConnectionString());

    /// <summary>Configura o contexto para a base de dados associada à ligação da fixture.</summary>
    public static DbContextOptionsBuilder<TContext> UseBaseDeTeste<TContext>(
        this DbContextOptionsBuilder<TContext> opcoes,
        SqliteConnection ligacao)
        where TContext : DbContext =>
        EmSqlServer ? opcoes.UseSqlServer(CadeiaDe(ligacao)) : opcoes.UseSqlite(ligacao);

    /// <inheritdoc cref="UseBaseDeTeste{TContext}"/>
    public static DbContextOptionsBuilder UseBaseDeTeste(this DbContextOptionsBuilder opcoes, SqliteConnection ligacao) =>
        EmSqlServer ? opcoes.UseSqlServer(CadeiaDe(ligacao)) : opcoes.UseSqlite(ligacao);

    /// <summary>Cria o esquema: o do modelo em SQLite, o das migrations em SQL Server.</summary>
    public static void CriarEsquemaDeTeste(this DatabaseFacade baseDeDados)
    {
        if (EmSqlServer) baseDeDados.Migrate();
        else baseDeDados.EnsureCreated();
    }

    /// <inheritdoc cref="CriarEsquemaDeTeste"/>
    public static async Task CriarEsquemaDeTesteAsync(this DatabaseFacade baseDeDados)
    {
        if (EmSqlServer) await baseDeDados.MigrateAsync();
        else await baseDeDados.EnsureCreatedAsync();
    }

    /// <summary>
    /// Grava os pedidos alterados como dados antigos, anteriores à migration <c>I112_ModeloDadosV07</c> (I112): por
    /// exemplo, um pedido sem nenhum ponto, que o m3 aceitava. A migration criou as restrições novas
    /// <c>WITH NOCHECK</c>, por isso essas linhas podem existir numa BD real e o código continua a tratá-las.
    /// </summary>
    /// <remarks>Desliga as restrições <c>CHECK</c> só durante esta gravação e volta a ligá-las logo a seguir.</remarks>
    public static async Task GravarDadosAntigosAsync(this DbContext db)
    {
        if (EmSqlServer)
        {
            await db.Database.ExecuteSqlRawAsync("ALTER TABLE [Participacoes] NOCHECK CONSTRAINT ALL");
            await db.SaveChangesAsync();
            await db.Database.ExecuteSqlRawAsync("ALTER TABLE [Participacoes] CHECK CONSTRAINT ALL");
            return;
        }

        await db.Database.ExecuteSqlRawAsync("PRAGMA ignore_check_constraints = ON");
        await db.SaveChangesAsync();
        await db.Database.ExecuteSqlRawAsync("PRAGMA ignore_check_constraints = OFF");
    }

    /// <summary>Cadeia de ligação da BD SQL Server associada à ligação da fixture; cria a BD na primeira vez.</summary>
    private static string CadeiaDe(SqliteConnection ligacao)
    {
        // Corre em cada DbContext criado. Uma BD já criada lê-se sem o bloqueio (a tabela aceita leituras em
        // paralelo): com o bloqueio, um contexto esperava pelo CREATE ou DROP DATABASE de outro teste, que sob carga
        // demora segundos, e um pedido à espera dos mapas passava o limite de 10 s (504 no I110_150).
        if (Bases.TryGetValue(ligacao, out var conhecida)) return conhecida;

        lock (CriacaoDeBases)
        {
            if (Bases.TryGetValue(ligacao, out var existente)) return existente;

            var nome = $"CampusCarpool_Suite_{Guid.NewGuid():N}";
            ExecutarNoServidor($"CREATE DATABASE [{nome}]");

            var cadeia = new SqlConnectionStringBuilder(Integration.SqlServerFactAttribute.ObterConnectionString())
            {
                InitialCatalog = nome
            }.ConnectionString;

            Bases.Add(ligacao, cadeia);
            ligacao.Disposed += (_, _) => Apagar(nome, cadeia);

            return cadeia;
        }
    }

    private static void Apagar(string nome, string cadeia)
    {
        try
        {
            using (var ligacao = new SqlConnection(cadeia)) SqlConnection.ClearPool(ligacao);

            lock (CriacaoDeBases)
                ExecutarNoServidor($"ALTER DATABASE [{nome}] SET SINGLE_USER WITH ROLLBACK IMMEDIATE; DROP DATABASE [{nome}]");
        }
        catch (SqlException)
        {
            // A limpeza não pode fazer falhar o teste; a BD desaparece com o contentor.
        }
    }

    private static void ExecutarNoServidor(string sql)
    {
        using var ligacao = new SqlConnection(Integration.SqlServerFactAttribute.ObterConnectionString());
        ligacao.Open();
        using var comando = ligacao.CreateCommand();
        comando.CommandText = sql;
        comando.CommandTimeout = 120;
        comando.ExecuteNonQuery();
    }
}

/// <summary>Teste que usa SQL próprio do SQLite; fica saltado quando a suite corre em SQL Server.</summary>
[AttributeUsage(AttributeTargets.Method, AllowMultiple = false)]
public sealed class SoSqliteFactAttribute : FactAttribute
{
    public SoSqliteFactAttribute()
    {
        if (BaseDeDadosDeTeste.EmSqlServer) Skip = "Usa SQL próprio do SQLite.";
    }
}

/// <summary>
/// Teste da <see cref="Integration.AplicacaoReal"/> que só prova alguma coisa em SQL Server (por exemplo, a coluna
/// <c>Versao</c>, que o SQLite não tem); fica saltado quando a suite corre em SQLite.
/// </summary>
/// <remarks>
/// O <see cref="Integration.SqlServerFactAttribute"/> não chega: só olha para a ligação, e a <c>AplicacaoReal</c> só usa
/// SQL Server com <see cref="BaseDeDadosDeTeste.VariavelModo"/> a <c>SqlServer</c> (passo «Test on SQL Server» da CI e
/// <c>scripts/testes-sqlserver.sh</c>). No passo com SQLite da CI a ligação existe, mas a aplicação usaria SQLite.
/// </remarks>
[AttributeUsage(AttributeTargets.Method, AllowMultiple = false)]
public sealed class SoSqlServerFactAttribute : FactAttribute
{
    public SoSqlServerFactAttribute()
    {
        if (!BaseDeDadosDeTeste.EmSqlServer)
            Skip = $"Só em SQL Server: definir {BaseDeDadosDeTeste.VariavelModo}=SqlServer e {Integration.SqlServerFactAttribute.VariavelLigacao}.";
    }
}
