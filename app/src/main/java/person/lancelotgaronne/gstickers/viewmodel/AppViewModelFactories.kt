package person.lancelotgaronne.gstickers.viewmodel

import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import person.lancelotgaronne.gstickers.GStickersApp

object AppViewModelFactories {

    fun packs(app: GStickersApp) = viewModelFactory {
        initializer {
            PacksViewModel(app, app.repository, app.archiveService)
        }
    }

    fun detail(app: GStickersApp, packId: String) = viewModelFactory {
        initializer {
            PackDetailViewModel(app, app.repository, packId)
        }
    }
}
