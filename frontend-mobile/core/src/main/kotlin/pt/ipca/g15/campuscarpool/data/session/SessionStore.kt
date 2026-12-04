package pt.ipca.g15.campuscarpool.data.session
import pt.ipca.g15.campuscarpool.domain.model.Sessao

/** Onde a sessão fica guardada entre arranques (no Android, cifrada; nos testes, em memória). */
interface SessionStore {
    /** Sessão guardada, ou null se não houver ou não se conseguir ler. */
    fun ler(): Sessao?

    /** Guarda a sessão, substituindo a anterior. */
    fun guardar(sessao: Sessao)

    /** Apaga a sessão guardada. */
    fun limpar()
}
