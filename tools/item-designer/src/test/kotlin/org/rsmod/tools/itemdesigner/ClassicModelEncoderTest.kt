package org.rsmod.tools.itemdesigner

import dev.openrune.OsrsCacheProvider
import dev.openrune.ServerCacheManager
import dev.openrune.cache.filestore.definition.ModelDecoder
import dev.openrune.definition.codec.ModelCodec
import dev.openrune.definition.type.ItemType
import dev.openrune.definition.type.model.MeshDecodingOption
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import io.netty.buffer.Unpooled
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ClassicModelEncoderTest {
    @Test
    fun `game models survive an encode and decode round trip`() {
        val cache = ServerCacheManager.init(241)
        try {
            val items = HashMap<Int, ItemType>()
            OsrsCacheProvider.ItemDecoder(241).load(cache, items)
            val decoder = ModelDecoder(cache, listOf(MeshDecodingOption.ScaleVersionedMesh))

            for (name in listOf("obj.abyssal_whip", "obj.dragon_scimitar", "obj.torva_helm")) {
                val item = requireNotNull(items[name.asRSCM(RSCMType.OBJ)]) { "Missing item $name" }
                for (modelId in listOf(item.inventoryModel, item.maleModel0).filter { it > 0 }) {
                    val original = EditableModel.from(decoder.getModel(modelId))
                    val bytes = ClassicModelEncoder.encode(original)
                    val decoded =
                        EditableModel.from(
                            ModelCodec(modelId, listOf(MeshDecodingOption.ScaleVersionedMesh))
                                .read(Unpooled.wrappedBuffer(bytes))
                        )

                    val label = "$name model $modelId"
                    assertArrayEquals(original.vx, decoded.vx, "$label x")
                    assertArrayEquals(original.vy, decoded.vy, "$label y")
                    assertArrayEquals(original.vz, decoded.vz, "$label z")
                    assertArrayEquals(original.vskin, decoded.vskin, "$label vertex labels")
                    assertArrayEquals(original.fa, decoded.fa, "$label face a")
                    assertArrayEquals(original.fb, decoded.fb, "$label face b")
                    assertArrayEquals(original.fc, decoded.fc, "$label face c")
                    assertArrayEquals(original.color, decoded.color, "$label colours")
                    assertArrayEquals(original.alpha, decoded.alpha, "$label alphas")
                    assertArrayEquals(original.priority, decoded.priority, "$label priorities")
                    assertTrue(original.flat.contentEquals(decoded.flat), "$label shading")
                    println("$label OK: ${original.vertexCount} vertices, ${original.faceCount} faces, ${bytes.size} bytes")
                }
            }
        } finally {
            cache.close()
        }
    }
}
