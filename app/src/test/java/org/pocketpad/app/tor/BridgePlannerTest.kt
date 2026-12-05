package org.pocketpad.app.tor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BridgePlannerTest {

    @Test
    fun eachModeStartsWithTheExpectedStage() {
        assertEquals(BridgeStage.DIRECT, BridgePlanner.initialStage(BridgeMode.AUTO))
        assertEquals(BridgeStage.DIRECT, BridgePlanner.initialStage(BridgeMode.DIRECT))
        assertEquals(BridgeStage.SNOWFLAKE, BridgePlanner.initialStage(BridgeMode.SNOWFLAKE))
        assertEquals(BridgeStage.OBFS4, BridgePlanner.initialStage(BridgeMode.OBFS4))
    }

    @Test
    fun automaticModeMovesOnlyAfterTheTimeouts() {
        assertNull(BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.DIRECT, 0))
        assertNull(BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.DIRECT, BridgePlanner.DIRECT_SECONDS - 1))
        assertEquals(BridgeStage.SNOWFLAKE, BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.DIRECT, BridgePlanner.DIRECT_SECONDS))
        assertNull(BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.SNOWFLAKE, BridgePlanner.SNOWFLAKE_SECONDS - 1))
        assertEquals(BridgeStage.OBFS4, BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.SNOWFLAKE, BridgePlanner.SNOWFLAKE_SECONDS))
    }

    @Test
    fun obfs4IsTheLastStage() {
        assertNull(BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.OBFS4, 100_000))
    }

    @Test
    fun manualModesNeverSwitchOnTheirOwn() {
        for (mode in listOf(BridgeMode.DIRECT, BridgeMode.SNOWFLAKE, BridgeMode.OBFS4)) {
            for (stage in BridgeStage.values()) {
                assertNull(BridgePlanner.nextStage(mode, stage, 1_000_000))
            }
        }
    }

    @Test
    fun regionsUseTheCountryCodesOfTheBuiltInLists() {
        assertEquals("IR", BridgeRegion.IRAN.countryCode)
        assertEquals("ZZ", BridgeRegion.OTHER.countryCode)
    }

    @Test
    fun customModeStartsWithTheUsersOwnBridgesAndStaysThere() {
        assertEquals(BridgeStage.CUSTOM, BridgePlanner.initialStage(BridgeMode.CUSTOM))
        assertNull(BridgePlanner.nextStage(BridgeMode.CUSTOM, BridgeStage.CUSTOM, 1_000_000, hasCustom = true))
    }

    @Test
    fun automaticModeUsesTheUsersBridgesBeforeTheBuiltInOnesWhenTheyExist() {
        val s = BridgePlanner.SNOWFLAKE_SECONDS
        assertEquals(BridgeStage.CUSTOM, BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.SNOWFLAKE, s, hasCustom = true))
        assertEquals(BridgeStage.OBFS4, BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.SNOWFLAKE, s, hasCustom = false))
        assertNull(BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.CUSTOM, BridgePlanner.CUSTOM_SECONDS - 1, hasCustom = true))
        assertEquals(BridgeStage.OBFS4, BridgePlanner.nextStage(BridgeMode.AUTO, BridgeStage.CUSTOM, BridgePlanner.CUSTOM_SECONDS, hasCustom = true))
    }
}
