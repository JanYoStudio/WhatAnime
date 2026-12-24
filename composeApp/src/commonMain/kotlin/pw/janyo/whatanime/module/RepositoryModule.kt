package pw.janyo.whatanime.module

import org.koin.dsl.module
import pw.janyo.whatanime.Configure
import pw.janyo.whatanime.SettingsStorage
import pw.janyo.whatanime.model.QuotaRefreshTracker
import pw.janyo.whatanime.repository.QuotaGateway
import pw.janyo.whatanime.model.SearchPreferences
import pw.janyo.whatanime.repository.AnimationRepository
import pw.janyo.whatanime.repository.ImageSearchGateway
import pw.janyo.whatanime.repository.HistoryGateway
import pw.janyo.whatanime.repository.RepositoryImageSearchGateway

val repositoryModule = module {
    single { AnimationRepository(get(), get()) }
    single<QuotaGateway> { get<AnimationRepository>() }
    single { QuotaRefreshTracker() }
    single<SettingsStorage> { Configure }
    single<HistoryGateway> { get<AnimationRepository>() }
    single {
        val storage = get<SettingsStorage>()
        SearchPreferences(storage.cutBorders, storage.hideSex, storage.preferWebp)
    }
    single<ImageSearchGateway> { RepositoryImageSearchGateway(get()) }
}