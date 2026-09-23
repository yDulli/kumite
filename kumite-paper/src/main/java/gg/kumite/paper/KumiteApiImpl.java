package gg.kumite.paper;

import gg.kumite.api.KumiteApi;

/**
 * Implementation of the public API, registered with Bukkit's services manager.
 *
 * @param version running plugin version
 */
record KumiteApiImpl(String version) implements KumiteApi {
}
