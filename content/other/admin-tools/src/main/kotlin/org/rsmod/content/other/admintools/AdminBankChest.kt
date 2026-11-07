package org.rsmod.content.other.admintools

import org.rsmod.api.script.onOpHeld1
import org.rsmod.content.interfaces.bank.tryOpenBank
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/** The bank chest item: "Open" opens the bank from anywhere. */
class AdminBankChest : PluginScript() {
    override fun ScriptContext.startup() {
        onOpHeld1(CHEST) { if (requireAdmin()) tryOpenBank() }
    }

    private companion object {
        const val CHEST = "obj.pattern_fruit_blast_dummy"
    }
}
