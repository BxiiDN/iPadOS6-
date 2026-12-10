package com.bxiidn.ipados6.core

/**
 * The four states every check, component and profile uses.
 * VERIFIED: measured working on this device. PARTIAL: measured, works with limits.
 * UNTESTED: not measured (or nothing to measure yet). FAILED: measured and does not work.
 */
enum class Status {
    VERIFIED, PARTIAL, UNTESTED, FAILED;

    companion object {
        fun parse(s: String): Status = entries.firstOrNull { it.name.equals(s.trim(), true) } ?: UNTESTED

        /** The weakest of several results: FAILED wins, then UNTESTED, then PARTIAL. */
        fun worst(list: Collection<Status>): Status = when {
            list.isEmpty() -> UNTESTED
            FAILED in list -> FAILED
            UNTESTED in list -> UNTESTED
            PARTIAL in list -> PARTIAL
            else -> VERIFIED
        }
    }
}
