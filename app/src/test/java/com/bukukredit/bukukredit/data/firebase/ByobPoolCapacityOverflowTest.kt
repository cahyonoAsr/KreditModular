package com.bukukredit.bukukredit.data.firebase

import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ByobPoolCapacityOverflowTest {

    private fun makePool(
        projectId: String,
        label: String,
        priorityOrder: Int,
        maxTenants: Int = 25,
        assignedTenantsCount: Int = 0,
        active: Boolean = true,
        autoAssignNewUsers: Boolean = true,
        plan: String = ByobPoolServer.PLAN_SPARK
    ): ByobPoolServer = ByobPoolServer(
        id = projectId,
        firebaseBackendLabel = label,
        firebaseProjectId = projectId,
        firebaseApiKey = "AIzaSyTestPoolKey1234567890abcdef",
        firebaseApplicationId = "1:123456789012:android:abcdef1234567890",
        firebaseDatabaseId = "(default)",
        active = active,
        autoAssignNewUsers = autoAssignNewUsers,
        firebasePlan = plan,
        maxTenants = maxTenants,
        assignedTenantsCount = assignedTenantsCount,
        priorityOrder = priorityOrder
    )

    private fun makeLicense(email: String, projectId: String): SuperUserLicense = SuperUserLicense(
        id = email,
        email = email,
        displayName = email.substringBefore("@"),
        firebaseBackendEnabled = true,
        firebaseProjectId = projectId
    )

    @Test
    fun `when Pool 1 is full, new customer automatically overflows to Pool 2`() {
        val pool1 = makePool("bk-pool-z-first", "Pool Auto-BYOB 1", priorityOrder = 1, maxTenants = 25, assignedTenantsCount = 25)
        val pool2 = makePool("bk-pool-a-second", "Pool Auto-BYOB 2", priorityOrder = 2, maxTenants = 25, assignedTenantsCount = 4)
        val pool3 = makePool("bk-pool-b-third", "Pool Auto-BYOB 3", priorityOrder = 3, maxTenants = 25, assignedTenantsCount = 0)

        val chosen = ByobPoolServer.pickNextAvailable(listOf(pool3, pool2, pool1))
        assertNotNull(chosen)
        assertEquals("bk-pool-a-second", chosen?.firebaseProjectId)
    }

    @Test
    fun `when Pool 1 and Pool 2 are full, new customer automatically overflows to Pool 3`() {
        val pool1 = makePool("bk-pool-01", "Pool 1", priorityOrder = 1, maxTenants = 25, assignedTenantsCount = 25)
        val pool2 = makePool("bk-pool-02", "Pool 2", priorityOrder = 2, maxTenants = 25, assignedTenantsCount = 25)
        val pool3 = makePool("bk-pool-03", "Pool 3", priorityOrder = 3, maxTenants = 25, assignedTenantsCount = 0)

        val chosen = ByobPoolServer.pickNextAvailable(listOf(pool1, pool2, pool3))
        assertEquals("bk-pool-03", chosen?.firebaseProjectId)
    }

    @Test
    fun `paused Pool 1 is skipped automatically even if it has free slots`() {
        val pool1 = makePool("bk-pool-01", "Pool 1", priorityOrder = 1, maxTenants = 25, assignedTenantsCount = 2, active = false)
        val pool2 = makePool("bk-pool-02", "Pool 2", priorityOrder = 2, maxTenants = 25, assignedTenantsCount = 10, active = true)

        val chosen = ByobPoolServer.pickNextAvailable(listOf(pool1, pool2))
        assertEquals("bk-pool-02", chosen?.firebaseProjectId)
    }

    @Test
    fun `when all active pools are full, falls back to least saturated pool and flags critical alert`() {
        val pool1 = makePool("bk-pool-01", "Pool 1", priorityOrder = 1, maxTenants = 10, assignedTenantsCount = 12)
        val pool2 = makePool("bk-pool-02", "Pool 2", priorityOrder = 2, maxTenants = 25, assignedTenantsCount = 25)

        val chosen = ByobPoolServer.pickNextAvailable(listOf(pool1, pool2))
        // pool1 = 120%, pool2 = 100% -> pool2 chosen as safety net
        assertEquals("bk-pool-02", chosen?.firebaseProjectId)

        val summary = ByobPoolCapacityCalculator.analyze(
            poolServers = listOf(pool1, pool2),
            useLicensesAsAuthoritativeCount = false
        )
        assertTrue(summary.allActivePoolsFull)
        assertEquals(PoolCapacityHealth.CRITICAL, summary.health)
        assertEquals(2, summary.fullPoolServers)
        assertEquals(0, summary.totalRemainingSlots)
    }

    @Test
    fun `calculator computes accurate Spark quotas, statuses, and cloud drift reconciliation`() {
        val pool1 = makePool("bk-pool-01", "Pool 1", priorityOrder = 1, maxTenants = 2, assignedTenantsCount = 0)
        val pool2 = makePool("bk-pool-02", "Pool 2", priorityOrder = 2, maxTenants = 25, assignedTenantsCount = 1)
        val pool3 = makePool("bk-pool-03", "Pool 3", priorityOrder = 3, maxTenants = 200, assignedTenantsCount = 0, plan = ByobPoolServer.PLAN_BLAZE)

        val licenses = listOf(
            makeLicense("toko1@example.com", "bk-pool-01"),
            makeLicense("toko2@example.com", "bk-pool-01"),
            makeLicense("toko3@example.com", "bk-pool-02")
        )

        val summary = ByobPoolCapacityCalculator.analyze(
            poolServers = listOf(pool3, pool1, pool2),
            licenses = licenses,
            useLicensesAsAuthoritativeCount = true
        )

        assertFalse(summary.allActivePoolsFull)
        assertEquals(3, summary.totalAssignedTenants)
        assertEquals(227, summary.totalMaxTenants)
        assertEquals(224, summary.totalRemainingSlots)
        assertEquals("bk-pool-02", summary.nextAutoAssignSnapshot?.server?.firebaseProjectId)

        val snap1 = summary.snapshots[0]
        val snap2 = summary.snapshots[1]
        val snap3 = summary.snapshots[2]

        assertEquals(PoolServerAllocationStatus.FULL_OVERFLOWED, snap1.status)
        assertTrue(snap1.needsCloudCountReconcile) // stored 0 vs live 2
        assertEquals(PoolServerAllocationStatus.ACTIVE_RECEIVING, snap2.status)
        assertFalse(snap2.needsCloudCountReconcile) // stored 1 vs live 1
        assertEquals(PoolServerAllocationStatus.STANDBY_NEXT, snap3.status)
        assertEquals(FirebasePlanTier.BLAZE, snap3.plan)
        assertEquals(4, snap1.quotaBars.size)
        assertEquals(FirebasePlanTier.SPARK.storageQuotaMb, snap1.plan.storageQuotaMb)
        assertEquals(50_000, snap1.plan.dailyReadsQuota)
        assertEquals(20_000, snap1.plan.dailyWritesQuota)
    }
}
