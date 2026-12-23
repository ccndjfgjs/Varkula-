package com.varkula.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserControlTest {

    @Test
    fun defaultOwner_isAgent_andCommandsRun() {
        val c = BrowserControl()
        assertEquals(BrowserOwner.AGENT, c.owner.value)
        assertTrue(c.isAgent)
        assertTrue(c.authorizeAgentCommand(c.epoch()))
    }

    @Test
    fun afterUserTakesControl_commandsAreDenied() {
        val c = BrowserControl()
        val started = c.epoch()
        c.takeByUser()
        assertEquals(BrowserOwner.USER, c.owner.value)
        assertFalse(c.isAgent)
        assertFalse(c.authorizeAgentCommand(started))
        // Даже команда, начатая уже под управлением пользователя, не выполняется.
        assertFalse(c.authorizeAgentCommand(c.epoch()))
    }

    @Test
    fun oldCommand_doesNotRunAfterTakeoverEvenWhenControlReturned() {
        val c = BrowserControl()
        val old = c.epoch()
        c.takeByUser()
        c.giveToAgent()
        // Возврат управления не воскрешает команду из старой очереди.
        assertFalse(c.authorizeAgentCommand(old))
        assertEquals(BrowserOwner.AGENT, c.owner.value)
        // А новая команда после явной передачи управления — выполняется.
        assertTrue(c.authorizeAgentCommand(c.epoch()))
    }

    @Test
    fun secondTakeover_invalidatesCommandsStartedAfterFirstReturn() {
        val c = BrowserControl()
        c.takeByUser()
        c.giveToAgent()
        val startedWhileAgent = c.epoch()
        assertTrue(c.authorizeAgentCommand(startedWhileAgent))
        c.takeByUser()
        assertFalse(c.authorizeAgentCommand(startedWhileAgent))
    }

    @Test
    fun epochGrowsOnlyOnTakeover() {
        val c = BrowserControl()
        val e0 = c.epoch()
        c.giveToAgent()
        assertEquals(e0, c.epoch())
        c.takeByUser()
        assertEquals(e0 + 1, c.epoch())
        c.giveToAgent()
        assertEquals(e0 + 1, c.epoch())
        c.takeByUser()
        assertEquals(e0 + 2, c.epoch())
    }
}
