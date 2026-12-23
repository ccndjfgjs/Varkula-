package com.varkula.app.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Кто управляет вкладкой встроенного браузера. */
enum class BrowserOwner { AGENT, USER }

/**
 * Правило владения вкладкой. Владелец меняется только явными действиями пользователя:
 * «Взять управление», «Передать агенту», открытие адреса вручную.
 *
 * Команда агента запоминает [epoch] в момент начала и сверяет его прямо перед исполнением.
 * Если за это время был перехват, команда не выполняется — даже если управление уже вернули.
 * Так ни одна команда из старой очереди не начинает выполняться после перехвата.
 */
class BrowserControl {
    private val _owner = MutableStateFlow(BrowserOwner.AGENT)
    val owner: StateFlow<BrowserOwner> = _owner

    @Volatile
    private var generation: Int = 0

    val isAgent: Boolean
        get() = _owner.value == BrowserOwner.AGENT

    /** Номер поколения управления: растёт при каждом перехвате пользователем. */
    fun epoch(): Int = generation

    /** Пользователь берёт управление: кнопка «Взять управление» или открытие адреса вручную. */
    fun takeByUser() {
        generation++
        _owner.value = BrowserOwner.USER
    }

    /** Пользователь явно возвращает управление агенту. Старые команды это не воскрешает. */
    fun giveToAgent() {
        _owner.value = BrowserOwner.AGENT
    }

    /** Можно ли выполнять команду агента, начатую в поколении [startEpoch]. */
    fun authorizeAgentCommand(startEpoch: Int): Boolean =
        _owner.value == BrowserOwner.AGENT && generation == startEpoch
}
