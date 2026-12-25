package com.fifokit.app.data.cloud

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.fifokit.app.data.RosterPreferences
import com.fifokit.app.data.RosterRepository
import com.fifokit.app.data.local.RosterDatabase
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.util.concurrent.TimeUnit

class RosterSyncWorker(
    context: Context,
    workerParameters: WorkerParameters
) : CoroutineWorker(context, workerParameters) {

    override suspend fun doWork(): Result {
        val uid = inputData.getString(USER_ID)
            ?: return Result.failure()

        if (FirebaseAuth.getInstance().currentUser?.uid != uid) {
            return Result.success()
        }

        return try {
            val database = RosterDatabase.getInstance(applicationContext)
            val syncManager = RosterCloudSyncManager(
                context = applicationContext,
                rosterRepository = RosterRepository(database.rosterDao()),
                rosterPreferences = RosterPreferences(applicationContext)
            )

            withTimeout(60_000L) {
                syncManager.sync(uid)
            }

            Result.success()
        } catch (error: TimeoutCancellationException) {
            retryWhileSignedIn(uid, error)
        } catch (error: CancellationException) {
            // WorkManager reschedules work when its network constraint is lost.
            throw error
        } catch (error: Exception) {
            retryWhileSignedIn(uid, error)
        }
    }

    private fun retryWhileSignedIn(uid: String, error: Exception): Result {
        if (FirebaseAuth.getInstance().currentUser?.uid != uid) {
            return Result.success()
        }

        Log.w("RosterCloudSync", "Automatic roster sync will retry", error)
        return Result.retry()
    }

    companion object {
        private const val USER_ID = "roster_sync_user_id"

        fun enqueue(context: Context, uid: String?) {
            if (uid.isNullOrBlank() ||
                FirebaseAuth.getInstance().currentUser?.uid != uid
            ) {
                return
            }

            val request = OneTimeWorkRequestBuilder<RosterSyncWorker>()
                .setInputData(workDataOf(USER_ID to uid))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    30L,
                    TimeUnit.SECONDS
                )
                .build()

            // Append so a save during an active sync always gets a later pass.
            // Each pass reads the latest saved rosters, including after an offline retry.
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(
                    "roster-sync-$uid",
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    request
                )
        }
    }
}
