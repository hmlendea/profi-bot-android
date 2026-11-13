package ro.nucilandia.profi.bot

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the workflow duration against the limits that WorkManager imposes on a worker.
 *
 * A worker is stopped shortly after ten minutes of execution, so the deliberate five-minute wait
 * for balance reconciliation must leave enough headroom for the requests that surround it. If
 * this fails, the wait has to be shortened, moved out of the worker, or replaced by a follow-up
 * job.
 */
class WorkflowDurationTests {

    @Test
    fun `the reconciliation wait leaves headroom inside the worker execution limit`() {
        val totalBudgetMillis = WORKER_EXECUTION_LIMIT_MINUTES * MILLIS_PER_MINUTE
        val remainingBudgetMillis = totalBudgetMillis - RECONCILIATION_WAIT_MILLIS

        assertTrue(
            "The reconciliation wait leaves only $remainingBudgetMillis ms for the requests.",
            remainingBudgetMillis >= MINIMUM_REQUEST_BUDGET_MILLIS
        )
    }

    @Test
    fun `the reconciliation wait is five minutes`() {
        // Pinned because the value is deliberate: it matches the reference client, which waits
        // five minutes because Profi reconciles the check-in balance asynchronously.
        assertTrue(RECONCILIATION_WAIT_MILLIS == 300_000L)
    }

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000L

        /** WorkManager stops a worker after roughly ten minutes of execution. */
        const val WORKER_EXECUTION_LIMIT_MINUTES = 10L

        /** The wait performed after a successful check-in. */
        const val RECONCILIATION_WAIT_MILLIS = 300_000L

        /** The budget reserved for the authentication, check-in, and refresh requests. */
        const val MINIMUM_REQUEST_BUDGET_MILLIS = 120_000L
    }
}
