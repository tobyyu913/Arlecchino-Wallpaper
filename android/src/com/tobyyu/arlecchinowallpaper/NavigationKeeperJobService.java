package com.tobyyu.arlecchinowallpaper;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Rechecks HyperOS navigation settings hourly while Arlecchino gestures are enabled. */
public final class NavigationKeeperJobService extends JobService {
  private static final int JOB_ID = 13131;
  private static final long INTERVAL_MS = 60L * 60L * 1000L;
  private static final long FLEX_MS = 15L * 60L * 1000L;

  static void updateSchedule(Context context, boolean enabled) {
    JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    if (scheduler == null) return;
    boolean shouldRun = enabled
        && QuickSettingsAccessibilityService.featureRequested(context)
        && QuickSettingsAccessibilityService.isConnected()
        && QuickSettingsAccessibilityService.isAccessibilityServiceEnabled(context)
        && QuickSettingsAccessibilityService.hasSecureSettingsPermission(context);
    if (!shouldRun) {
      scheduler.cancel(JOB_ID);
      return;
    }
    JobInfo job = new JobInfo.Builder(JOB_ID,
        new ComponentName(context, NavigationKeeperJobService.class))
        .setPersisted(true)
        .setPeriodic(INTERVAL_MS, FLEX_MS)
        .build();
    scheduler.schedule(job);
  }

  @Override public boolean onStartJob(JobParameters params) {
    boolean shouldEnforce = QuickSettingsAccessibilityService.featureRequested(this)
        && QuickSettingsAccessibilityService.isConnected()
        && QuickSettingsAccessibilityService.isAccessibilityServiceEnabled(this)
        && QuickSettingsAccessibilityService.hasSecureSettingsPermission(this);
    if (shouldEnforce) QuickSettingsAccessibilityService.enforceNavigation(this);
    else {
      updateSchedule(this, false);
      QuickSettingsAccessibilityService.restoreNavigation(this);
    }
    return false;
  }

  @Override public boolean onStopJob(JobParameters params) { return true; }
}
