package com.avtoolbox.app.ui.screens.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.avtoolbox.app.AVToolboxApp
import kotlinx.coroutines.launch

class ProfileViewModel : ViewModel() {

    private val repo = AVToolboxApp.instance.settingsRepository

    val darkMode = repo.darkMode
    val useSystemTheme = repo.useSystemTheme
    val themeColor = repo.themeColor

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { repo.setDarkMode(enabled) }
    }

    fun setUseSystemTheme(enabled: Boolean) {
        viewModelScope.launch { repo.setUseSystemTheme(enabled) }
    }

    fun setThemeColor(argb: Int) {
        viewModelScope.launch { repo.setThemeColor(argb) }
    }
}
