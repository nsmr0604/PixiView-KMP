package me.matsumo.fanbox.core.repository.di

import me.matsumo.fanbox.core.repository.DesktopDownloadExecution
import me.matsumo.fanbox.core.repository.DesktopDownloadStorage
import me.matsumo.fanbox.core.repository.DownloadPostsRepository
import me.matsumo.fanbox.core.repository.GuestCacheFactory
import me.matsumo.fanbox.core.repository.createDownloadRepository
import me.matsumo.fanbox.core.repository.createGuestCache
import org.koin.core.module.Module
import org.koin.dsl.module

actual val repositorySubModule: Module = module {
    single<DownloadPostsRepository> {
        createDownloadRepository(
            storage = DesktopDownloadStorage(
                fanboxRepository = get(),
                userDataStore = get(),
            ),
            userDataStore = get(),
            fanboxRepository = get(),
            scope = get(),
            parallelism = 2,
            execution = DesktopDownloadExecution,
        )
    }

    single<GuestCacheFactory> { GuestCacheFactory(::createGuestCache) }
}
