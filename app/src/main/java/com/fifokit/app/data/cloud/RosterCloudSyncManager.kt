package com.fifokit.app.data.cloud

import android.content.Context
import androidx.room.withTransaction
import com.fifokit.app.data.RosterPreferences
import com.fifokit.app.data.RosterRepository
import com.fifokit.app.data.cloud.model.CloudRoster
import com.fifokit.app.data.local.RosterEntity
import com.fifokit.app.data.local.RosterDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.google.firebase.auth.FirebaseAuth

data class RosterSyncResult(
    val uploaded: Int,
    val downloaded: Int,
    val unchanged: Int
)

class RosterCloudSyncManager(
    context: Context,
    private val rosterRepository: RosterRepository,
    private val rosterPreferences: RosterPreferences,
    private val cloudRepository: CloudRepository = CloudRepository()
) {

    private val deviceIdProvider =
        DeviceIdProvider(context)

    private val rosterDatabase =
        RosterDatabase.getInstance(context)

    suspend fun sync(
        uid: String
    ): RosterSyncResult = syncMutex.withLock {
        syncRosters(uid)
    }

    private suspend fun syncRosters(
        uid: String
    ): RosterSyncResult {

        requireCurrentUser(uid)

        val deviceId =
            deviceIdProvider.getDeviceId()

        val localRosters =
            rosterRepository.ensureCloudIds()

        val cloudRosters =
            cloudRepository.getRosters(uid)

        val activeRosterId =
            rosterPreferences.activeRosterId.first()

        val selectedStates =
            rosterPreferences.selectedStates.first()

        val localByCloudId =
            localRosters.associateBy {
                requireNotNull(it.cloudId)
            }

        val cloudById =
            cloudRosters.associateBy { it.id }

        val allIds =
            localByCloudId.keys + cloudById.keys

        var uploaded = 0
        var downloaded = 0
        var unchanged = 0

        for (cloudId in allIds) {

            // A save may have completed while the server request was in flight.
            val local =
                rosterRepository.getRosterByCloudIdIncludingDeleted(cloudId)

            val cloud =
                cloudById[cloudId]

            requireCurrentUser(uid)

            when {

                local != null && cloud == null -> {

                    cloudRepository.saveRoster(
                        uid = uid,
                        roster = local.toCloudRoster(
                            deviceId = deviceId,
                            selectedStates = selectedStates,
                            isActive =
                                local.id == activeRosterId
                        )
                    )

                    uploaded++
                }

                local == null && cloud != null -> {

                    if (applyCloudRosterIfUnchanged(uid, cloud, local)) {
                        downloaded++
                    } else {
                        unchanged++
                    }
                }

                local != null && cloud != null -> {

                    when {

                        // Cloud deletion always wins over an active local copy.
                        cloud.isDeleted && !local.isDeleted -> {


                            if (applyCloudRosterIfUnchanged(uid, cloud, local)) {
                                downloaded++
                            } else {
                                unchanged++
                            }
                        }

                        // Local deletion always wins over an active cloud copy.
                        local.isDeleted && !cloud.isDeleted -> {

                            cloudRepository.saveRoster(
                                uid = uid,
                                roster = local.toCloudRoster(
                                    deviceId = deviceId,
                                    selectedStates = selectedStates,
                                    isActive = false
                                )
                            )

                            uploaded++
                        }

                        // Same state: newest edit wins.
                        local.updatedAt > cloud.updatedAt -> {

                            cloudRepository.saveRoster(
                                uid = uid,
                                roster = local.toCloudRoster(
                                    deviceId = deviceId,
                                    selectedStates = selectedStates,
                                    isActive =
                                        local.id == activeRosterId
                                )
                            )

                            uploaded++
                        }

                        cloud.updatedAt > local.updatedAt -> {

                            if (applyCloudRosterIfUnchanged(uid, cloud, local)) {
                                downloaded++
                            } else {
                                unchanged++
                            }
                        }

                        cloud.selectedStates.toSet() !=
                                selectedStates -> {

                            cloudRepository.saveRoster(
                                uid = uid,
                                roster = local.toCloudRoster(
                                    deviceId = deviceId,
                                    selectedStates =
                                        selectedStates,
                                    isActive =
                                        local.id ==
                                                activeRosterId
                                )
                            )

                            uploaded++
                        }

                        else -> {
                            unchanged++
                        }
                    }
                }
            }
        }

        return RosterSyncResult(
            uploaded = uploaded,
            downloaded = downloaded,
            unchanged = unchanged
        )
    }

    private fun requireCurrentUser(uid: String) {
        check(FirebaseAuth.getInstance().currentUser?.uid == uid) {
            "The signed-in account changed during roster sync"
        }
    }

    private suspend fun applyCloudRosterIfUnchanged(
        uid: String,
        cloud: CloudRoster,
        expectedLocal: RosterEntity?
    ): Boolean = rosterDatabase.withTransaction {
        val current =
            rosterRepository.getRosterByCloudIdIncludingDeleted(cloud.id)
        requireCurrentUser(uid)

        // Keep edits saved while sync was running. Their queued work will upload them.
        if (current != expectedLocal) {
            return@withTransaction false
        }

        rosterRepository.upsertRosterFromCloud(cloud.toRosterEntity())
        true
    }

    companion object {
        // Manual sync and background workers use different manager instances.
        private val syncMutex = Mutex()
    }

    private fun RosterEntity.toCloudRoster(
        deviceId: String,
        selectedStates: Set<String>,
        isActive: Boolean
    ): CloudRoster {

        return CloudRoster(
            id = requireNotNull(cloudId),
            name = name,
            pattern = pattern,
            isCustomRoster = isCustomRoster,
            customWorkDays = customWorkDays,
            customOffDays = customOffDays,
            startDate = startDate,
            isShutdownRoster = isShutdownRoster,
            endDate = endDate,
            scheduleSegmentsJson =
                scheduleSegmentsJson,
            shutdownsJson = "[]",
            selectedStates =
                selectedStates.sorted(),
            isActive = isActive && !isDeleted,
            isDeleted = isDeleted,
            deletedAt = deletedAt ?: 0L,
            createdAt = createdAt,
            updatedAt = updatedAt,
            deviceId = deviceId,
            schemaVersion = 4,
            ownerId = FirebaseAuth.getInstance().currentUser?.uid.orEmpty(),
        )
    }

    private fun CloudRoster.toRosterEntity(): RosterEntity {

        return RosterEntity(
            cloudId = id,
            name = name,
            pattern = pattern,
            startDate = startDate,
            isCustomRoster = isCustomRoster,
            customWorkDays = customWorkDays,
            customOffDays = customOffDays,
            isShutdownRoster = isShutdownRoster,
            endDate = endDate,
            scheduleSegmentsJson =
                scheduleSegmentsJson,
            shutdownsJson = "[]",
            createdAt = createdAt,
            updatedAt = updatedAt,
            isDeleted = isDeleted,
            deletedAt = deletedAt.takeIf { it > 0L }
        )
    }
}