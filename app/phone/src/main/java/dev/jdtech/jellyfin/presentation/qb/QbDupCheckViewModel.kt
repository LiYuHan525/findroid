package dev.jdtech.jellyfin.presentation.qb

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jdtech.jellyfin.amane.AmaneConfig
import dev.jdtech.jellyfin.qb.DupCheckResult
import dev.jdtech.jellyfin.qb.LibraryDupChecker
import dev.jdtech.jellyfin.qb.QbTorrent
import dev.jdtech.jellyfin.repository.JellyfinRepository
import javax.inject.Inject

@HiltViewModel
class QbDupCheckViewModel
@Inject
constructor(
    private val jellyfinRepository: JellyfinRepository,
) : ViewModel() {

    suspend fun checkDuplicates(
        query: String,
        incomingHashes: Set<String>,
        incomingTags: Set<String>,
        isOfflineMode: Boolean,
        amaneConfig: AmaneConfig,
        qbTorrents: List<QbTorrent>,
    ): DupCheckResult =
        LibraryDupChecker.check(
            query = query,
            incomingHashes = incomingHashes,
            incomingTags = incomingTags,
            jellyfinRepository = jellyfinRepository,
            isOfflineMode = isOfflineMode,
            amaneConfig = amaneConfig,
            qbTorrents = qbTorrents,
        )
}
