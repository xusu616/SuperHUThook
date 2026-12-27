package dev.xvsu.hutwatch

import org.junit.Assert.*
import org.junit.Test

class ModuleLogLevelTest {
    @Test fun infoExcludesDebugAndKeepsFailures() {
        assertFalse(ModuleLogLevel.INFO.accepts(ModuleLogLevel.DEBUG))
        assertTrue(ModuleLogLevel.INFO.accepts(ModuleLogLevel.INFO))
        assertTrue(ModuleLogLevel.INFO.accepts(ModuleLogLevel.ERROR))
        assertFalse(ModuleLogLevel.ERROR.accepts(ModuleLogLevel.WARN))
    }

    @Test fun disabledLoggingProducesNoLevel() {
        for (level in ModuleLogLevel.entries) assertFalse(ModuleLogLevel.OFF.accepts(level))
        assertFalse(ModuleLogLevel.DEBUG.accepts(ModuleLogLevel.OFF))
    }
}
