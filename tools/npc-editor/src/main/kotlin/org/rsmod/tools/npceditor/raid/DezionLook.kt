package org.rsmod.tools.npceditor.raid

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import dev.openrune.cache.filestore.definition.ModelDecoder
import dev.openrune.definition.type.model.MeshDecodingOption
import dev.openrune.filesystem.Cache
import java.io.File
import org.rsmod.tools.itemdesigner.ClassicModelEncoder
import org.rsmod.tools.itemdesigner.EditableModel
import org.rsmod.tools.npceditor.ModelBaker
import org.rsmod.tools.npceditor.PartEdit

/**
 * Dresses Dezion in his own gear: the Deathplate set, Weapon XX's crossbow in his right hand and
 * its thrown axe in his left, where his NPC-editor project had Sanguine Torva, a dragon hunter
 * crossbow and Dharok's greataxe. Each weapon is fitted to the frame of the one it replaces, so it
 * sits in the hand exactly where the old one did under his dual-wield animations.
 *
 * The project keeps every old part, hidden, so the editor can switch any of them back on; the
 * original project is saved once alongside it as `dezion_savaage.sanguine.json`. Writes the two
 * fitted weapon models to the Dezion pack, the baked look to the custom-bosses pack, and the
 * project file. Usage: DezionLook <cache dir>
 */
fun main(args: Array<String>) {
    val cache = Cache.load(File(args.getOrElse(0) { ".data/cache/LIVE" }).toPath())
    val decoder = ModelDecoder(cache, listOf(MeshDecodingOption.ScaleVersionedMesh))
    val models = HashMap<Int, EditableModel>()
    fun model(id: Int) = models.getOrPut(id) { EditableModel.from(requireNotNull(decoder.getModel(id)) { "No model $id" }) }

    val dezionPack = File("content/bosses/dezion/pack/src/main/resources/pack/models")
    val bossPack = File("content/bosses/custom-bosses/pack/src/main/resources/pack/models")
    val projectFile = File("content/bosses/custom-bosses/editor/dezion_savaage.json")
    val backup = File(projectFile.parentFile, "dezion_savaage.sanguine.json")
    if (!backup.exists()) projectFile.copyTo(backup)

    // the generated gear, under the model ids the pack gives it (see the Dezion pack's gamevals)
    models[HELM] = Deathplate.helm(model(ANKOU_MASK))
    models[BODY] = Deathplate.body(model(TORVA_BODY))
    models[LEGS] = Deathplate.legs(model(TORVA_LEGS))
    models[XX_BOW] = Deathplate.crossbowLike(model(DHCB))
    models[XX_AXE] = Deathplate.axeLike(model(DHAROK_AXE))
    File(dezionPack, "weapon_xx_dezion_bow.dat").writeBytes(ClassicModelEncoder.encode(models.getValue(XX_BOW)))
    File(dezionPack, "weapon_xx_dezion_axe.dat").writeBytes(ClassicModelEncoder.encode(models.getValue(XX_AXE)))

    val json = jacksonObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
    val project = json.readTree(backup) as ObjectNode
    val parts = project.get("parts") as ArrayNode
    val oldParts = parts.map { it as ObjectNode }
    val newParts = json.createArrayNode()
    fun part(id: Int, label: String, like: ObjectNode? = null) =
        (like?.deepCopy() ?: json.createObjectNode()).apply {
            put("model", id); put("label", label); put("visible", true); put("rigged", true)
            set<ObjectNode>("sourceRecolour", json.createObjectNode()); set<ObjectNode>("recolour", json.createObjectNode())
        }
    newParts.add(part(HELM, "Deathplate helm"))
    newParts.add(part(BODY, "Deathplate platebody"))
    newParts.add(part(LEGS, "Deathplate platelegs"))
    newParts.add(part(XX_BOW, "Weapon XX (right hand)", oldParts.first { it.get("model").asInt() == DHCB }))
    newParts.add(part(XX_AXE, "Weapon XX axe (left hand)", oldParts.first { it.get("model").asInt() == DHAROK_AXE }))
    for (old in oldParts) {
        val keep = old.get("model").asInt() in KEEP && old.get("visible").asBoolean()
        newParts.add(old.deepCopy().put("visible", keep))
    }
    project.set<ArrayNode>("parts", newParts)
    projectFile.writeText(json.writerWithDefaultPrettyPrinter().writeValueAsString(project))

    val edits = newParts.map { json.treeToValue(it, PartEdit::class.java) }
    val recolour = json.convertValue(project.get("recolour"), Map::class.java).entries.associate { (k, v) -> k.toString().toInt() to (v as Number).toInt() }
    val baked = ModelBaker.bake(edits.map { it to model(it.model) }, recolour)
    File(bossPack, "custom_npc_dezion_savaage.dat").writeBytes(ClassicModelEncoder.encode(baked))
    println("Dezion: ${baked.vertexCount} vertices, ${baked.faceCount} faces (${edits.count { it.visible }} visible parts)")
}

private const val ANKOU_MASK = 31747
private const val TORVA_BODY = 49450
private const val TORVA_LEGS = 49448
private const val DHCB = 42741
private const val DHAROK_AXE = 6702

private const val HELM = 64300
private const val BODY = 64302
private const val LEGS = 64304
private const val XX_BOW = 64312
private const val XX_AXE = 64313

/** Old parts still worn: the Ankou gloves and socks (hands and feet the Deathplate leaves bare). */
private val KEEP = setOf(31779, 31820)
