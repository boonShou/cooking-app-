package com.example.cookingrecipeui

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build

class MealScheduleCheckJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        Thread {
            try {
                val upcoming = MealScheduleRepository.getMealsWithinNext24Hours(applicationContext)
                if (upcoming.isNotEmpty()) {
                    MealNotificationHelper.showUpcomingMealsSummaryNotification(
                        applicationContext,
                        upcoming
                    )
                }
            } finally {
                jobFinished(params, false)
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        return true
    }

    companion object {
        private const val JOB_ID_MEAL_CHECK = 8008
        private const val PERIODIC_INTERVAL_MILLIS = 6L * 60L * 60L * 1000L // Every 6 hours

        fun schedulePeriodicJob(context: Context) {
            val jobScheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                ?: return

            val componentName = ComponentName(context, MealScheduleCheckJobService::class.java)
            val builder = JobInfo.Builder(JOB_ID_MEAL_CHECK, componentName)
                .setPeriodic(PERIODIC_INTERVAL_MILLIS)
                .setPersisted(true)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setRequiresBatteryNotLow(true)
            }

            try {
                jobScheduler.schedule(builder.build())
            } catch (_: Exception) {
            }
        }
    }
}
