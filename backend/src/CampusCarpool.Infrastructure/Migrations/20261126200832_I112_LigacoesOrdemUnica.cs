using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace CampusCarpool.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class I112_LigacoesOrdemUnica : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropIndex(
                name: "IX_LigacoesExternas_UtilizadorId",
                table: "LigacoesExternas");

            // Dados antigos podem ter a ordem repetida, o que impediria o índice único: renumera 1, 2, 3… por
            // utilizador, pela ordem que já tinham. Não apaga nenhuma ligação.
            migrationBuilder.Sql("""
                EXEC(N'
                    WITH Numeradas AS (
                        SELECT Ordem, ROW_NUMBER() OVER (PARTITION BY UtilizadorId ORDER BY Ordem, Id) AS Nova
                        FROM LigacoesExternas)
                    UPDATE Numeradas SET Ordem = Nova;');
                """);

            migrationBuilder.CreateIndex(
                name: "IX_LigacoesExternas_UtilizadorId_Ordem",
                table: "LigacoesExternas",
                columns: new[] { "UtilizadorId", "Ordem" },
                unique: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropIndex(
                name: "IX_LigacoesExternas_UtilizadorId_Ordem",
                table: "LigacoesExternas");

            migrationBuilder.CreateIndex(
                name: "IX_LigacoesExternas_UtilizadorId",
                table: "LigacoesExternas",
                column: "UtilizadorId");
        }
    }
}
