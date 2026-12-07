package com.daffa.jarvis

enum class CommandRisk {
    READ_ONLY,
    OPEN_APP,
    SENSITIVE,
    DESTRUCTIVE
}

object CommandPolicy {
    fun requiresConfirmation(risk: CommandRisk): Boolean {
        return when (risk) {
            CommandRisk.READ_ONLY, CommandRisk.OPEN_APP -> false
            CommandRisk.SENSITIVE, CommandRisk.DESTRUCTIVE -> true
        }
    }

    fun canExecuteAutomatically(risk: CommandRisk): Boolean {
        return !requiresConfirmation(risk)
    }
}
