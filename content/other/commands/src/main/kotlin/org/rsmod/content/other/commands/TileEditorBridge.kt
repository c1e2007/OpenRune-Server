package org.rsmod.content.other.commands

import com.github.michaelbull.logging.InlineLogger
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import jakarta.inject.Inject
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.script.onEvent
import org.rsmod.api.script.onGameStartup
import org.rsmod.game.loc.LocEntity
import org.rsmod.game.loc.LocInfo
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag
import org.rsmod.routefinder.loc.LocLayerConstants
import org.rsmod.api.game.process.GameLifecycle

/**
 * Lets the in-game Tile Painter plugin change the live world: place and remove real locs and set
 * tile walkability, so its edits show up (with collision) straight away. Listens on loopback only,
 * and every request is queued and run on the game thread. None of this is saved: the plugin keeps
 * the edits, sends them again when you log back in, and its export is what makes them permanent.
 */
class TileEditorBridge
@Inject
constructor(private val locRepo: LocRepository, private val collision: CollisionFlagMap) : PluginScript() {
    private val logger = InlineLogger()
    private val queue = ConcurrentLinkedQueue<() -> Unit>()
    /** What tiles were before the editor changed their walkability, so it can put them back. */
    private val walkBefore = HashMap<CoordGrid, Boolean>()

    override fun ScriptContext.startup() {
        onGameStartup { listen() }
        onEvent<GameLifecycle.LateCycle> { drain() }
    }

    private fun drain() {
        while (true) {
            val job = queue.poll() ?: return
            runCatching(job).onFailure { logger.warn(it) { "Tile editor request failed" } }
        }
    }

    private fun listen() {
        val server = runCatching {
            HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0)
        }.getOrElse {
            logger.warn(it) { "Tile editor bridge couldn't open port $PORT" }
            return
        }
        server.createContext("/") { ex -> handle(ex) }
        server.executor = null
        server.start()
        logger.info { "Tile editor bridge listening on 127.0.0.1:$PORT" }
    }

    private fun handle(ex: HttpExchange) {
        val q = ex.requestURI.rawQuery.orEmpty().split('&').filter { '=' in it }.associate {
            it.substringBefore('=') to it.substringAfter('=')
        }
        fun int(k: String) = q.getValue(k).toInt()
        val code = runCatching {
            when (ex.requestURI.path) {
                "/ping" -> Unit
                "/loc/add" -> {
                    val coords = CoordGrid(int("x"), int("z"), int("level"))
                    val (id, shape, angle) = Triple(int("id"), int("shape"), int("angle"))
                    queue += {
                        locRepo.add(LocInfo(LocLayerConstants.of(shape), coords, LocEntity(id, shape, angle)), Int.MAX_VALUE)
                    }
                }
                "/loc/del" -> {
                    val coords = CoordGrid(int("x"), int("z"), int("level"))
                    val (id, shape) = int("id") to int("shape")
                    queue += {
                        locRepo.findAll(coords).firstOrNull { it.id == id && it.shapeId == shape }
                            ?.let { locRepo.del(it, Int.MAX_VALUE) }
                    }
                }
                "/walk" -> {
                    val (x, z, level) = Triple(int("x"), int("z"), int("level"))
                    val restore = q["restore"] == "1"
                    val blocked = !restore && int("blocked") == 1
                    queue += {
                        val key = CoordGrid(x, z, level)
                        val now = (collision[x, z, level] and CollisionFlag.BLOCK_WALK) != 0
                        val was = walkBefore.getOrPut(key) { now }
                        val want = if (restore) was else blocked
                        if (want) collision.add(x, z, level, CollisionFlag.BLOCK_WALK)
                        else collision.remove(x, z, level, CollisionFlag.BLOCK_WALK)
                        if (restore) walkBefore.remove(key)
                    }
                }
                else -> error("unknown path")
            }
            200
        }.getOrElse { 400 }
        ex.sendResponseHeaders(code, -1)
        ex.close()
    }

    private companion object {
        const val PORT = 43612
    }
}
