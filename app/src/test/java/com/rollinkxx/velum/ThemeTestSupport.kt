package com.rollinkxx.velum

import android.content.Context
import androidx.appcompat.view.ContextThemeWrapper
import org.robolectric.RuntimeEnvironment

/**
 * Layout dashboard memakai atribut tema (`?attr/velum*`), jadi inflate harus
 * memakai konteks ber-tema aplikasi. `RuntimeEnvironment.getApplication()` tidak
 * membawa tema manifest pada Robolectric, sehingga test membungkusnya eksplisit.
 */
internal object ThemeTestSupport {
    fun context(theme: AppTheme = AppTheme.OBSIDIAN): Context =
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), ThemeController.styleRes(theme))
}
