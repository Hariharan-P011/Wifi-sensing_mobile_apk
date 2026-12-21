package com.example.wifisensemobile.mode

/** One plain-language explanation shown by the "?" next to a technical term. */
data class GlossaryEntry(val title: String, val text: String)

/**
 * One plain sentence per term. UI code writes `Explain("dBm")`; the term is looked up case-insensitively, and a unit test
 * checks that every term used in the UI exists here. Keep each text to one short sentence a non-technical user can follow.
 */
object Glossary {
    private val entries: List<GlossaryEntry> = listOf(
        GlossaryEntry("dBm", "The unit for Wi-Fi signal strength: closer to zero is stronger, so -50 is strong and -80 is weak."),
        GlossaryEntry("RSSI", "The signal strength your phone measures from a router, in dBm."),
        GlossaryEntry("signal", "How strongly your phone hears the router at one spot; weak signal means slow or dropping Wi-Fi."),
        GlossaryEntry("channel", "The slice of the radio band a router talks on; routers on the same or nearby channels slow each other down."),
        GlossaryEntry("band", "The radio frequency family a router uses: 2.4 GHz reaches farther, 5 GHz is faster but weaker through walls."),
        GlossaryEntry("2.4 GHz", "The older, longer-range Wi-Fi band: it goes through walls better but is slower and more crowded."),
        GlossaryEntry("5 GHz", "The newer Wi-Fi band: it is faster and less crowded but loses more signal through walls."),
        GlossaryEntry("channel width", "How wide a slice of the band a router uses; wider is faster but more easily disturbed by neighbours."),
        GlossaryEntry("MHz", "Megahertz, the unit for channel width and radio frequency."),
        GlossaryEntry("SSID", "The name of a Wi-Fi network, as you see it in your phone's Wi-Fi list."),
        GlossaryEntry("BSSID", "The unique hardware address of one router radio, written like aa:bb:cc:dd:ee:ff."),
        GlossaryEntry("access point", "A device that sends out Wi-Fi: usually your router, or an extender or mesh unit."),
        GlossaryEntry("router", "The box that creates your home Wi-Fi; in this app it is the device you are surveying."),
        GlossaryEntry("vendor", "The company that made the router, guessed from the first part of its hardware address."),
        GlossaryEntry("congestion", "How crowded a channel is with other nearby networks; a high score means more slowdowns."),
        GlossaryEntry("interference", "Other networks talking on nearly the same channel, which makes your Wi-Fi slower."),
        GlossaryEntry("coverage", "The share of your space where the signal is strong enough for the thing you do, such as video calls."),
        GlossaryEntry("heatmap", "A colour map of signal strength across your plan: bright is strong, dark is weak."),
        GlossaryEntry("reading", "One signal measurement taken at one spot while you stand still."),
        GlossaryEntry("uncertainty", "How far the estimated signal on the map may be off; it is smallest next to your readings."),
        GlossaryEntry("link speed", "The speed your phone and router can negotiate from the signal alone; real downloads are lower."),
        GlossaryEntry("RMSE", "The typical size of the model's errors against your readings, in dB; smaller means a better fit."),
        GlossaryEntry("P0", "The signal the model expects one metre from the router."),
        GlossaryEntry("path loss", "How much signal is lost as it travels away from the router."),
        GlossaryEntry("path-loss exponent", "How quickly signal fades with distance in your building; about 2 in open space and 3 or more with many walls."),
        GlossaryEntry("wall loss", "How many dB of signal a wall takes away; brick and concrete take far more than drywall."),
        GlossaryEntry("leave-one-out", "A check that hides each reading in turn and predicts it, so the error shows how well the model guesses spots you did not measure."),
        GlossaryEntry("extender", "A device that repeats your router's Wi-Fi to reach farther, but it needs a good signal from the router and shares its speed."),
        GlossaryEntry("mesh", "Several matching Wi-Fi units that work together as one network to cover a home."),
        GlossaryEntry("wired mesh", "A mesh unit joined to the router by a network cable, so it keeps full speed wherever you put it."),
        GlossaryEntry("backhaul", "The link that carries a mesh unit's or extender's traffic back to the router; a weak backhaul slows everything behind it."),
        GlossaryEntry("DFS", "Some 5 GHz channels must give way to weather radar, so a router may switch channels on its own when it hears it."),
        GlossaryEntry("drone watch", "An experimental check that looks for Wi-Fi links that behave like a drone's controller link."),
        GlossaryEntry("round trip", "How long a message takes to reach your router and come back, in milliseconds; under 10 is healthy."),
        GlossaryEntry("packet loss", "Data that never arrives; even a few percent makes calls and games stutter."),
        GlossaryEntry("jitter", "How much the delay jumps around from one moment to the next; high jitter breaks video calls."),
        GlossaryEntry("survey", "One saved walk through your space that records signal at many spots.")
    )

    private val byKey: Map<String, GlossaryEntry> = entries.associateBy { it.title.lowercase() }

    /** Every term, in display order. */
    val terms: List<String> get() = entries.map { it.title }

    /** The entry for [term] (case-insensitive), or null when the glossary has none. */
    fun lookup(term: String): GlossaryEntry? = byKey[term.trim().lowercase()]
}
