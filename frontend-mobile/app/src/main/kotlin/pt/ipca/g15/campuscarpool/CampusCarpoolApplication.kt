package pt.ipca.g15.campuscarpool
import android.app.Application
import pt.ipca.g15.campuscarpool.data.remote.PedidosFirebaseService
import pt.ipca.g15.campuscarpool.di.AppContainer

/** Aplicação Android: cria uma vez o contentor de dependências (`AppContainer`). */
class CampusCarpoolApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    /** No arranque, cria o canal dos push, para o Android o usar mesmo com a app fechada. */
    override fun onCreate() {
        super.onCreate()
        PedidosFirebaseService.criarCanal(this)
    }
}
