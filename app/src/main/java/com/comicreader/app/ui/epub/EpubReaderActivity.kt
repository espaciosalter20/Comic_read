package com.comicreader.app.ui.epub

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.comicreader.app.R
import com.comicreader.app.core.epub.EpubSession
import com.comicreader.app.data.repository.ComicRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi

/**
 * Lector EPUB inmersivo basado en el navegador de Readium.
 * La interfaz del sistema se oculta y aparece con un gesto desde el borde.
 */
@OptIn(ExperimentalReadiumApi::class, FlowPreview::class)
class EpubReaderActivity : FragmentActivity() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun comicRepository(): ComicRepository
    }

    private lateinit var navigator: EpubNavigatorFragment

    override fun onCreate(savedInstanceState: Bundle?) {
        val session = EpubSession.current
        if (session == null) {
            // El proceso se recreó y la publicación ya no está en memoria
            super.onCreate(null)
            finish()
            return
        }

        // La FragmentFactory debe fijarse antes de super.onCreate para que
        // Android pueda recrear el fragmento tras un cambio de configuración.
        supportFragmentManager.fragmentFactory = EpubNavigatorFactory(session.publication)
            .createFragmentFactory(initialLocator = session.initialLocator)
        super.onCreate(savedInstanceState)

        val container = FrameLayout(this).apply { id = R.id.epub_navigator_container }
        setContentView(container)
        enterImmersiveMode()
        // La pantalla no se apaga sola mientras se lee
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (savedInstanceState == null) {
            supportFragmentManager.commitNow {
                add(R.id.epub_navigator_container, EpubNavigatorFragment::class.java, Bundle(), NAVIGATOR_TAG)
            }
        }
        navigator = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as EpubNavigatorFragment

        val repository = EntryPointAccessors
            .fromApplication(applicationContext, Dependencies::class.java)
            .comicRepository()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                navigator.currentLocator
                    .debounce(PROGRESS_DEBOUNCE_MS)
                    .collect { locator ->
                        repository.saveEpubProgress(
                            comicId = session.comicId,
                            locatorJson = locator.toJSON().toString(),
                            totalProgression = locator.locations.totalProgression ?: 0.0
                        )
                    }
            }
        }
    }

    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) EpubSession.close()
    }

    companion object {
        private const val NAVIGATOR_TAG = "epub_navigator"
        private const val PROGRESS_DEBOUNCE_MS = 1_000L

        fun intent(context: Context) = Intent(context, EpubReaderActivity::class.java)
    }
}
