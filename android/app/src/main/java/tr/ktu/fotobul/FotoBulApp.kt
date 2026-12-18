package tr.ktu.fotobul

import android.app.Application

class FotoBulApp : Application() {

    /** Uygulama genelindeki bağımlılıkları tutan elle kurulmuş kapsayıcı. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
