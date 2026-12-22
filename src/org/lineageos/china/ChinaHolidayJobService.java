// SPDX-License-Identifier: Apache-2.0
package org.lineageos.china;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Network-constrained refresh, independently scheduled in each app. */
public final class ChinaHolidayJobService extends JobService {
    private JobParameters active;
    @Override public boolean onStartJob(JobParameters params) {
        active = params;
        ChinaHolidaySync.requestRefresh(this, () -> {
            if (active == params) {
                active = null;
                jobFinished(params, false);
            }
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        if (active == params) active = null;
        return true;
    }
}
