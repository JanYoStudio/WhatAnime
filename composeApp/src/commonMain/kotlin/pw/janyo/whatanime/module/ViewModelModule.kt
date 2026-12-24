package pw.janyo.whatanime.module

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import pw.janyo.whatanime.viewmodel.DetailViewModel
import pw.janyo.whatanime.viewmodel.HistoryViewModel
import pw.janyo.whatanime.viewmodel.MainViewModel
import pw.janyo.whatanime.viewmodel.SettingsViewModel

val viewModelModule = module {
    viewModel { MainViewModel(get(), get(), get(), get(), savedStateHandle = get()) }
    viewModel { HistoryViewModel(get()) }
    viewModel { DetailViewModel(get(), get(), get()) }
    viewModel { SettingsViewModel(get(), get(), get(), get()) }
}