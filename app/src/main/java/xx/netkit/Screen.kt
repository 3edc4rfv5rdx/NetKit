package xx.netkit

/**
 * Every screen the app can show; one value is the whole navigation state, so it
 * survives recreation as a plain enum. The tools are the entries marked so, in
 * the order the home tiles show them.
 */
enum class Screen(val titleRes: Int, val isTool: Boolean = true) {
    HOME(R.string.app_name, isTool = false),
    SETTINGS(R.string.settings, isTool = false),
    PING(R.string.tool_ping),
    TRACEROUTE(R.string.tool_traceroute),
    MTR(R.string.tool_mtr),
    WIFI(R.string.tool_wifi),
    LAN(R.string.tool_lan),
    WOL(R.string.tool_wol),
    PORTS(R.string.tool_ports),
    DNS(R.string.tool_dns),
    HTTP(R.string.tool_http),
    IP_CALC(R.string.tool_ip_calc),
    ;

    companion object {
        val tools: List<Screen> = entries.filter { it.isTool }
    }
}
