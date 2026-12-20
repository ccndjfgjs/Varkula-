package com.varkula.app.agent

import com.varkula.app.model.AutonomyMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRulesTest {

    @Test
    fun auto_neverAsks() {
        assertFalse(needsApproval(AutonomyMode.AUTO, Risk.WRITE))
        assertFalse(needsApproval(AutonomyMode.AUTO, Risk.DANGEROUS))
    }

    @Test
    fun askAll_asksForEverythingExceptReads() {
        assertFalse(needsApproval(AutonomyMode.ASK_ALL, Risk.READ))
        assertTrue(needsApproval(AutonomyMode.ASK_ALL, Risk.WRITE))
        assertTrue(needsApproval(AutonomyMode.ASK_ALL, Risk.DANGEROUS))
    }

    @Test
    fun askRisky_asksOnlyForDangerous() {
        assertFalse(needsApproval(AutonomyMode.ASK_RISKY, Risk.READ))
        assertFalse(needsApproval(AutonomyMode.ASK_RISKY, Risk.WRITE))
        assertTrue(needsApproval(AutonomyMode.ASK_RISKY, Risk.DANGEROUS))
    }

    @Test
    fun parseJsonObject_fallsBackToEmptyObject() {
        assertEquals(0, com.varkula.app.net.parseJsonObject("не json").size)
        assertEquals("кофе", com.varkula.app.net.parseJsonObject("{\"q\":\"кофе\"}")["q"]!!.toString().trim('"'))
    }
}
