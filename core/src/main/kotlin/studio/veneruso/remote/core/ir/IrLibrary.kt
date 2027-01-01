package studio.veneruso.remote.core.ir

/** One remote from the database: button name to stored code. */
class IrRemote(val brand: String, val model: String, val buttons: Map<String, String>) {
    /** The button used to find out whether the appliance reacts. */
    val testButton: String = buttons.keys.firstOrNull { it.replace('_', ' ').lowercase() in POWER_NAMES }
        ?: buttons.keys.firstOrNull { it.lowercase().contains("power") }
        ?: buttons.keys.first()

    private companion object {
        val POWER_NAMES = setOf("power", "pwr", "on", "off", "power on", "power off", "on/off", "standby")
    }
}

object IrLibrary {
    /** Line format: brand, model, "name=code|name=code", separated by tabs. */
    fun parse(line: String): IrRemote? {
        val columns = line.split('\t')
        if (columns.size != 3) return null
        val buttons = columns[2].split('|').filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        return if (buttons.isEmpty()) null else IrRemote(columns[0], columns[1], buttons)
    }

    /**
     * The order in which to try a brand: one remote per different power code,
     * the most common code first, each represented by its richest remote.
     */
    fun candidates(remotes: List<IrRemote>): List<IrRemote> = remotes
        .groupBy { it.buttons.getValue(it.testButton) }.values
        .sortedByDescending { it.size }
        .map { group -> group.maxBy { it.buttons.size } }
}
