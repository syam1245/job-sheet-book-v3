package com.example.jobsheetbook.data.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.jobsheetbook.MainActivity
import com.example.jobsheetbook.R
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.NotificationStateRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.example.jobsheetbook.util.FollowUpState
import com.example.jobsheetbook.util.TechMechStatusUtil
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.Calendar
import java.util.concurrent.TimeUnit

@HiltWorker
class NotificationWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val jobDao: JobDao,
    private val jobEventDao: JobEventDao,
    private val chipLevelRepo: ChipLevelRepository,
    private val notificationStateRepo: NotificationStateRepository,
    private val partsOrderRepo: PartsOrderRepository
) : CoroutineWorker(context, params) {

    private enum class AlertSeverity { NORMAL, MEDIUM, CRITICAL }

    private data class AlertPayload(
        val title: String,
        val body: String,
        val severity: AlertSeverity
    )

    /**
     * Single source of truth for working hours enforcement.
     * Mon–Sat (Calendar.MONDAY=2 .. Calendar.SATURDAY=7), 10:00 AM–7:59 PM.
     * Notifications must NEVER fire outside this window for any rule type.
     */
    private fun isWithinWorkingHours(hour: Int, day: Int): Boolean {
        return hour in 10..19 && day in Calendar.MONDAY..Calendar.SATURDAY
    }

    private suspend fun getJobsMissingFinalCostCombined(
        jobDao: JobDao,
        chipLevelRepo: ChipLevelRepository
    ): List<com.example.jobsheetbook.data.local.entities.JobEntity> {
        val candidates = jobDao.getJobsMissingFinalCost()
        return candidates.filter { job ->
            if (job.isArchived || job.finalCostManualOverride) return@filter false
            val chipInfo = chipLevelRepo.getChipLevelInfo(job.jobId)
            com.example.jobsheetbook.util.CostUtil.resolveFinalCost(job.finalCost, chipInfo?.finalCost, job.finalCostManualOverride) == 0
        }
    }

    override suspend fun doWork(): Result = try {
        val cal = Calendar.getInstance()
        val currentHour = cal.get(Calendar.HOUR_OF_DAY)
        val currentMinute = cal.get(Calendar.MINUTE)
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)

        val ignoreTimeCheck = inputData.getBoolean("ignore_time_check", false)
        val isWorkingHours = isWithinWorkingHours(currentHour, dayOfWeek)
        val isReportGraceHour = currentHour == 20 && dayOfWeek in Calendar.MONDAY..Calendar.SATURDAY

        // ── Working-hours gate — MUST be first: no DAO queries, no channel creation before this ──
        if (!ignoreTimeCheck && !isWorkingHours) {
            // Allow the 19:30 daily report reminder grace window during 20:00-20:59 so hourly workers never miss it.
            if (isReportGraceHour) {
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                createNotificationChannel(notificationManager)
                if (notificationsEnabled(notificationManager)) {
                    val reportPrefs = context.getSharedPreferences("report_prefs", Context.MODE_PRIVATE)
                    val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT).format(cal.time)
                    val lastReminderDate = reportPrefs.getString("last_report_reminder_date", "")
                    if (com.example.jobsheetbook.util.NotificationSlotUtil.isSlotDue(
                            currentHour, currentMinute, 19, 30, today, lastReminderDate
                        ) && reportPrefs.getString("last_report_date", "") != today
                    ) {
                        if (sendReportReminderNotification(notificationManager)) {
                            reportPrefs.edit().putString("last_report_reminder_date", today).apply()
                        }
                    }
                }
            }
            Result.success()
        } else {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            createNotificationChannel(notificationManager)

            if (!notificationsEnabled(notificationManager)) {
                // Do not consume notification slots or increment reminder state while alerts are blocked.
                Result.success()
            } else {

            val missingCostPrefs = context.getSharedPreferences("missing_cost_prefs", Context.MODE_PRIVATE)
            val todayStr = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT).format(java.util.Date())

            // Missing-cost slots: 10:25, 13:00, 19:00 with GRACE_MINUTES = 150.
            // Windows: [10:25, 12:55), [13:00, 15:30), [19:00, 21:30) do not overlap, so order is chronological.
            val dueSlot = when {
                com.example.jobsheetbook.util.NotificationSlotUtil.isSlotDue(
                    currentHour, currentMinute, 10, 25, todayStr,
                    if (missingCostPrefs.getBoolean("last_missing_cost_notify_10_${todayStr}", false)) todayStr else null
                ) -> 10
                com.example.jobsheetbook.util.NotificationSlotUtil.isSlotDue(
                    currentHour, currentMinute, 13, 0, todayStr,
                    if (missingCostPrefs.getBoolean("last_missing_cost_notify_13_${todayStr}", false)) todayStr else null
                ) -> 13
                com.example.jobsheetbook.util.NotificationSlotUtil.isSlotDue(
                    currentHour, currentMinute, 19, 0, todayStr,
                    if (missingCostPrefs.getBoolean("last_missing_cost_notify_19_${todayStr}", false)) todayStr else null
                ) -> 19
                else -> null
            }

            if (dueSlot != null) {
                val missingCostJobs = getJobsMissingFinalCostCombined(jobDao, chipLevelRepo)
                if (missingCostJobs.isNotEmpty()) {
                    val slotKey = "last_missing_cost_notify_${dueSlot}_${todayStr}"
                    val title = "💰 ${missingCostJobs.size} Job(s) Missing Final Cost"
                    val jobList = missingCostJobs.take(5).joinToString("\n") { 
                        "• #${it.displayId} - ${it.customerName} (${it.status})" 
                    }
                    val body = if (missingCostJobs.size > 5) {
                        "$jobList\n...and ${missingCostJobs.size - 5} more. Update final cost before reporting."
                    } else {
                        "$jobList\nUpdate final cost before reporting."
                    }
                    val intent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        if (missingCostJobs.size == 1) {
                            putExtra("navigate_to_job", missingCostJobs.first().jobId)
                        }
                    }
                    val pendingIntent = PendingIntent.getActivity(
                        context,
                        888888,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val builder = NotificationCompat.Builder(context, "job_alerts")
                        .setSmallIcon(android.R.drawable.ic_dialog_info)
                        .setContentTitle(title)
                        .setContentText(body)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setDefaults(NotificationCompat.DEFAULT_ALL)
                        .setContentIntent(pendingIntent)
                        .setAutoCancel(true)
                    if (postNotification(notificationManager, 888888, builder.build())) {
                        missingCostPrefs.edit().putBoolean(slotKey, true).apply()
                    }
                }
            }


            val activeJobs = jobDao.getActiveJobsForNotification()
            val chipLevelData = chipLevelRepo.chipLevelData.value
            val lastStatusChangeByJobId = if (activeJobs.isEmpty()) {
                emptyMap()
            } else {
                jobEventDao
                    .getLastStatusChangeEvents(activeJobs.map { it.jobId })
                    .associateBy { it.jobId }
            }
        
        val todayMidnightMillis = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dueDateCal = Calendar.getInstance()
        val nowMs = System.currentTimeMillis()

        for (job in activeJobs) {
            val lastEvent = lastStatusChangeByJobId[job.jobId]
            val referenceTime = lastEvent?.timestamp ?: job.createdAt
            val daysElapsed = TimeUnit.MILLISECONDS.toDays((nowMs - referenceTime).coerceAtLeast(0L)).toInt()

            var title: String? = null
            var body: String? = null

            val displayId = job.displayId
            val customerName = job.customerName
            val make = job.make
            val model = job.model

            val currentStatus = job.status.trim()
            val statusEnum = com.example.jobsheetbook.domain.models.JobStatus.fromString(currentStatus)
            val isChipLevel = statusEnum == com.example.jobsheetbook.domain.models.JobStatus.CHIP_LEVEL ||
                statusEnum == com.example.jobsheetbook.domain.models.JobStatus.SENT_OUT

            val chipInfo = chipLevelData[job.jobId]
            val tmSince = chipInfo?.pickedUpAt ?: job.createdAt
            val tmDaysElapsed = TimeUnit.MILLISECONDS.toDays((nowMs - tmSince).coerceAtLeast(0L)).toInt()
            // Shared follow-up state — identical thresholds as ChipLevelTrackerScreen
            val followUpState = TechMechStatusUtil.getFollowUpState(
                isAtTechMech = isChipLevel,
                sinceMillis = tmSince
            )

            val daysUntilDue: Long? = job.dueDate?.let { dueDate ->
                dueDateCal.timeInMillis = dueDate
                dueDateCal.set(Calendar.HOUR_OF_DAY, 0)
                dueDateCal.set(Calendar.MINUTE, 0)
                dueDateCal.set(Calendar.SECOND, 0)
                dueDateCal.set(Calendar.MILLISECOND, 0)
                daysBetweenMidnightMillis(todayMidnightMillis, dueDateCal.timeInMillis)
            }
            val partsState = partsOrderRepo.getState(job.jobId)
            val partsOrderStatus = partsState?.orderStatus
            val isNotReadyOrTerminal = statusEnum != com.example.jobsheetbook.domain.models.JobStatus.READY &&
                statusEnum != com.example.jobsheetbook.domain.models.JobStatus.DELIVERED &&
                statusEnum != com.example.jobsheetbook.domain.models.JobStatus.RETURN

            val dueAlert: AlertPayload? = daysUntilDue?.let { days ->
                when {
                    // Rule 4A: Job Overdue
                    days < 0 && isNotReadyOrTerminal ->
                        AlertPayload(
                            "🚨 Due Date MISSED",
                            "Job #$displayId overdue by ${-days} days, customer may arrive.",
                            AlertSeverity.CRITICAL
                        )
                    // Rule 4B: Job Due Today
                    days == 0L && isNotReadyOrTerminal ->
                        AlertPayload(
                            "⚠️ Due Date TODAY",
                            "Job #$displayId must be ready TODAY!",
                            AlertSeverity.CRITICAL
                        )
                    // Rule 4B2: Job Due Tomorrow — notify in morning (10-12) or afternoon (15-17)
                    days == 1L && isNotReadyOrTerminal && (currentHour in 10..12 || currentHour in 15..17) ->
                        AlertPayload(
                            "⚠️ Due Date Tomorrow",
                            "Job #$displayId must be ready by EOD tomorrow.",
                            AlertSeverity.CRITICAL
                        )
                    // Rule 4C: Job Due in 3 Days (Chip-Level) — notify during morning window
                    days in 0..3 && isChipLevel && currentHour in 10..12 -> {
                        val tmDaysLeft = days - 2
                        val tmDeadlineText = when {
                            tmDaysLeft < 0 -> "TechMech deadline has passed."
                            tmDaysLeft == 0L -> "TechMech deadline is today."
                            else -> "TechMech deadline is $tmDaysLeft day(s) away."
                        }
                        AlertPayload(
                            "⚠️ Due in $days days",
                            "Follow up with TechMech for Job #$displayId, $tmDeadlineText",
                            AlertSeverity.MEDIUM
                        )
                    }
                    // Rule 4D: Job Due in 2 Days (Parts Pending) — notify in morning or midday window
                    days in 0..2 && (partsOrderStatus.equals("Pending", ignoreCase = true) || partsOrderStatus.equals("Ordered", ignoreCase = true)) && (currentHour in 10..12 || currentHour in 13..15) ->
                        AlertPayload(
                            "⚠️ Due in $days days",
                            "Parts still pending for Job #$displayId, may miss deadline.",
                            AlertSeverity.MEDIUM
                        )
                    else -> null
                }
            }

            val alert: AlertPayload? = dueAlert ?: when {
                // Rule 3C - Overdue at TechMech (delegated to TechMechStatusUtil)
                isChipLevel && followUpState == FollowUpState.OVERDUE -> AlertPayload(
                    "⚠️ TechMech Job Overdue",
                    "Job #$displayId | $customerName's $make $model has been at TechMech for $tmDaysElapsed days with NO update. Call TechMech immediately.",
                    AlertSeverity.CRITICAL
                )
                // Rule 3A - Needs follow-up at TechMech (delegated to TechMechStatusUtil)
                isChipLevel && followUpState == FollowUpState.NEEDS_FOLLOW_UP -> AlertPayload(
                    "TechMech Follow-Up Needed",
                    "Job #$displayId | $customerName's $make $model was sent to TechMech $tmDaysElapsed days ago with no update.",
                    AlertSeverity.MEDIUM
                )
                // Rule 2
                (currentStatus.equals("Work in-progress", ignoreCase = true) || currentStatus.equals("In Progress", ignoreCase = true)) && daysElapsed >= 4 -> AlertPayload(
                    "Repair Taking Longer Than Usual",
                    "Job #$displayId | $customerName's $make $model is in progress for $daysElapsed days. Any update on the repair?",
                    AlertSeverity.NORMAL
                )
                // Rule 4
                currentStatus.equals("Ready", ignoreCase = true) && daysElapsed >= 3 -> AlertPayload(
                    "Customer Not Collecting",
                    "Job #$displayId | $customerName's $make $model has been Ready for $daysElapsed days. Has the customer been contacted?",
                    AlertSeverity.NORMAL
                )
                // Rule 5
                currentStatus.equals("Pending", ignoreCase = true) && daysElapsed >= 5 -> AlertPayload(
                    "Pending Job Needs Attention",
                    "Job #$displayId | $customerName's $make $model has been on hold for $daysElapsed days. Is the pending reason resolved?",
                    AlertSeverity.NORMAL
                )
                // Rule 1
                currentStatus.equals("Received", ignoreCase = true) && daysElapsed >= 1 -> AlertPayload(
                    "Waiting for Work to Start",
                    "Job #$displayId | $customerName's $make $model has been sitting at Received for $daysElapsed day(s). Has work started yet?",
                    AlertSeverity.NORMAL
                )
                else -> null
            }

            if (alert != null) {
                title = alert.title
                body = alert.body
                val isActuallyCritical = alert.severity == AlertSeverity.CRITICAL
                val isMedium = alert.severity == AlertSeverity.MEDIUM

                // Never let an earlier non-critical snooze silence an escalated critical alert.
                if (!isActuallyCritical && notificationStateRepo.isSnoozed(job.jobId)) {
                    continue
                }

                val jobState = notificationStateRepo.getState(job.jobId)
                val nextCount = jobState.notifyCount + 1

                val cooldownMs = if (isActuallyCritical) {
                    TimeUnit.HOURS.toMillis(2)
                } else {
                    TimeUnit.HOURS.toMillis(12)
                }
                if (jobState.lastNotifiedAt > 0L && (nowMs - jobState.lastNotifiedAt) < cooldownMs) {
                    continue
                }

                if (nextCount > 5 && !isActuallyCritical) {
                    // Auto-snooze regular alerts after 5 fires
                    notificationStateRepo.snooze(job.jobId, weeks = 1)
                    continue
                } else if (nextCount > 3 && isMedium) {
                    // Medium alerts snooze after 3 fires
                    notificationStateRepo.snooze(job.jobId, weeks = 2)
                    continue
                }

                val jobNotificationId = (JOB_NOTIF_BASE + (job.jobId % 100_000L)).toInt()
                if (sendNotification(notificationManager, jobNotificationId, job.jobId, title, body)) {
                    notificationStateRepo.incrementCount(job.jobId)
                }
            }
        }

        // Parts order check loop
        val pendingParts = partsOrderRepo.getAllPendingStates()
        val partsPrefs = context.getSharedPreferences("parts_notify_prefs", Context.MODE_PRIVATE)
        val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT).format(java.util.Date())
        val activeJobsById = activeJobs.associateBy { it.jobId }
        val partsNowMs = System.currentTimeMillis()

        for (state in pendingParts) {
            val job = activeJobsById[state.jobId] ?: jobDao.getJobById(state.jobId) ?: continue
            val trimmedStatus = job.status.trim()
            if (job.isArchived ||
                trimmedStatus.equals("Delivered", ignoreCase = true) ||
                trimmedStatus.equals("Return", ignoreCase = true)
            ) {
                partsOrderRepo.clearState(state.jobId)
                continue
            }
            val displayId = job.displayId
            val customerName = job.customerName
            val make = job.make
            val model = job.model
            val parts = state.detectedParts.joinToString(", ")

            var pTitle: String? = null
            var pBody: String? = null
            var notificationId = 0

            val partsPendingDays = TimeUnit.MILLISECONDS.toDays(
                (partsNowMs - state.detectedAt).coerceAtLeast(0L)
            ).toInt()
            val orderedDaysAgo = state.orderedAt?.let {
                TimeUnit.MILLISECONDS.toDays((partsNowMs - it).coerceAtLeast(0L)).toInt()
            } ?: Int.MAX_VALUE

            var preferenceToMark: Pair<String, String>? = null
            val missedFridayKey = "friday_missed_notify_${state.jobId}"
            val detectedDay = Calendar.getInstance().apply { timeInMillis = state.detectedAt }
                .get(Calendar.DAY_OF_WEEK)
            val isMissedFridayDue = state.orderStatus == "Pending" &&
                dayOfWeek == Calendar.MONDAY &&
                detectedDay == Calendar.FRIDAY &&
                partsPendingDays <= 4 &&
                com.example.jobsheetbook.util.NotificationSlotUtil.isSlotDue(
                    currentHour, currentMinute, 10, 0, today, partsPrefs.getString(missedFridayKey, "")
                )
            val saturdayArrivalKey = "saturday_arrival_notify_${state.jobId}"
            val orderedDay = if (state.orderedAt != null) Calendar.getInstance().apply { timeInMillis = state.orderedAt }.get(Calendar.DAY_OF_WEEK) else -1
            val isSaturdayArrivalDue = state.orderStatus == "Ordered" &&
                dayOfWeek == Calendar.MONDAY &&
                orderedDay == Calendar.SATURDAY &&
                orderedDaysAgo <= 4 &&
                com.example.jobsheetbook.util.NotificationSlotUtil.isSlotDue(
                    currentHour, currentMinute, 10, 0, today, partsPrefs.getString(saturdayArrivalKey, "")
                )

            val lastPartsNotifyDate = partsPrefs.getString("last_parts_notify_${state.jobId}", "")
            val pastKey = "cutoffpast_notify_${state.jobId}"
            val cutoffKey = "cutoff_notify_${state.jobId}"
            val partsIdBase = PARTS_NOTIF_BASE + ((state.jobId % 10_000L) * 10L)

            if (isMissedFridayDue) {
                pTitle = "📦 Friday Order Missed"
                pBody = "Job #${displayId} | ${parts} not ordered Friday. Order now — parts arrive Monday. Complete job Monday from 10 AM."
                notificationId = (partsIdBase + 3).toInt()
                preferenceToMark = missedFridayKey to today
            } else if (state.confirmedOrder &&
                state.orderStatus == "Pending" &&
                partsPendingDays >= 3 &&
                lastPartsNotifyDate != today
            ) {
                pTitle = "📦 Parts Order Stuck (3+ Days)"
                pBody = "Job #${displayId} | ${customerName}'s ${make} needs: ${parts}. Pending for ${partsPendingDays} days — follow up with supplier or cancel."
                notificationId = (partsIdBase + 6).toInt()
                preferenceToMark = "last_parts_notify_${state.jobId}" to today
            } else if (state.confirmedOrder &&
                state.orderStatus == "Pending" &&
                currentHour in 10..17 &&
                lastPartsNotifyDate != today
            ) {
                pTitle = "📦 Parts Order Pending"
                pBody = "Job #${displayId} | ${customerName}'s ${make}: ${parts} order not placed yet. Open job to order via WhatsApp."
                notificationId = (partsIdBase + 5).toInt()
                preferenceToMark = "last_parts_notify_${state.jobId}" to today
            } else if (state.orderStatus == "Pending" &&
                currentHour >= 19 &&
                partsPrefs.getString(pastKey, "") != today
            ) {
                // "Courier Cutoff Passed" — fire once per day after 7 PM if not yet ordered
                pTitle = "🚨 Courier Cutoff Passed!"
                pBody = "Job #${displayId} | ${customerName}'s ${make} ${model}: ${parts} not ordered. Order first thing tomorrow morning."
                notificationId = (partsIdBase + 2).toInt()
                preferenceToMark = pastKey to today
            } else if (state.orderStatus == "Pending" &&
                currentHour >= 18 &&
                partsPrefs.getString(cutoffKey, "") != today
            ) {
                // "Order Before Cutoff" — fire once per day after 6 PM if not yet ordered
                pTitle = "⚠️ Order Parts Before Cutoff!"
                pBody = "Job #${displayId} needs: ${parts}. Order before 7 PM or customer waits another day!"
                notificationId = (partsIdBase + 1).toInt()
                preferenceToMark = cutoffKey to today
            } else if (isSaturdayArrivalDue) {
                pTitle = "📬 Parts Should Arrive Today"
                pBody = "Job #${displayId} | ${customerName}'s ${make} ${model}: ${parts} ordered Saturday. Check delivery and start repair."
                notificationId = (partsIdBase + 4).toInt()
                preferenceToMark = saturdayArrivalKey to today
            }

            if (pTitle != null && pBody != null) {
                val intent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("navigate_to_job", state.jobId)
                }
                val pendingIntent = PendingIntent.getActivity(
                    context, notificationId, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(context, "job_alerts")
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(pTitle)
                    .setContentText(pBody)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(pBody))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .addAction(0, "View Job", pendingIntent)

                if (postNotification(notificationManager, notificationId, builder.build())) {
                    preferenceToMark?.let { (key, value) -> partsPrefs.edit().putString(key, value).apply() }
                }
            }
        }

        // Remind at 7:30 PM (19:30) if report not yet generated today
        val reportPrefs = context.getSharedPreferences(
            "report_prefs", Context.MODE_PRIVATE)
        val lastReminderDate = reportPrefs.getString("last_report_reminder_date", "")
        val isReportReminderDue = com.example.jobsheetbook.util.NotificationSlotUtil.isSlotDue(
            currentHour, currentMinute, 19, 30, today, lastReminderDate
        )
        if (isReportReminderDue) {
            val lastReportDate = reportPrefs.getString("last_report_date", "")
            if (lastReportDate != today) {
                if (sendReportReminderNotification(notificationManager)) {
                    reportPrefs.edit().putString("last_report_reminder_date", today).apply()
                }
            }
        }

            Result.success()
            }
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        android.util.Log.e("NotificationWorker", "Error in NotificationWorker execution", e)
        if (runAttemptCount >= 3) Result.failure() else Result.retry()
    }

    private fun sendReportReminderNotification(manager: NotificationManager): Boolean {
        val builder = NotificationCompat.Builder(context, "job_alerts")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Daily Report Pending")
            .setContentText(
                "End of shift approaching. Don't forget to generate today's service report!")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
        return postNotification(manager, 999999, builder.build())
    }

    private fun sendNotification(manager: NotificationManager, notificationId: Int, jobId: Long, title: String, body: String): Boolean {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("navigate_to_job", jobId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, NotificationDismissReceiver::class.java).apply {
            putExtra("notification_id", notificationId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 1_000_000,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snooze1Intent = Intent(context, NotificationSnoozeReceiver::class.java).apply {
            putExtra("job_id", jobId)
            putExtra("snooze_weeks", 1)
            putExtra("notification_id", notificationId)
        }
        val snooze1PendingIntent = PendingIntent.getBroadcast(
            context, notificationId + 2_000_000, snooze1Intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snooze2Intent = Intent(context, NotificationSnoozeReceiver::class.java).apply {
            putExtra("job_id", jobId)
            putExtra("snooze_weeks", 2)
            putExtra("notification_id", notificationId)
        }
        val snooze2PendingIntent = PendingIntent.getBroadcast(
            context, notificationId + 3_000_000, snooze2Intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, "job_alerts")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .addAction(0, "View Job", pendingIntent)
            .addAction(0, "Dismiss", dismissPendingIntent)
            .addAction(0, "Snooze 1 Week", snooze1PendingIntent)
            .addAction(0, "Snooze 2 Weeks", snooze2PendingIntent)

        return postNotification(manager, notificationId, builder.build())
    }

    private fun notificationsEnabled(manager: NotificationManager): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return manager.getNotificationChannel("job_alerts")?.importance != NotificationManager.IMPORTANCE_NONE
        }
        return true
    }

    private fun postNotification(
        manager: NotificationManager,
        notificationId: Int,
        notification: android.app.Notification
    ): Boolean {
        return try {
            manager.notify(notificationId, notification)
            true
        } catch (e: SecurityException) {
            android.util.Log.w("NotificationWorker", "Notification permission was revoked while posting", e)
            false
        }
    }

    private fun createNotificationChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "job_alerts",
                "Job Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            channel.description = "Smart alerts for overdue or inactive jobs"
            channel.setShowBadge(true)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private val DAY_MILLIS = TimeUnit.DAYS.toMillis(1)
        private const val JOB_NOTIF_BASE = 10_000_000L
        private const val PARTS_NOTIF_BASE = 50_000_000L

        /**
         * Computes whole calendar days between two local-midnight timestamps, rounding
         * so +/- 1h DST transitions do not truncate a full day difference.
         */
        internal fun daysBetweenMidnightMillis(startMidnightMillis: Long, endMidnightMillis: Long): Long {
            return kotlin.math.round((endMidnightMillis - startMidnightMillis).toDouble() / DAY_MILLIS).toLong()
        }
    }
}
