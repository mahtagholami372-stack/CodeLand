package ir.codeland.app.ui3d

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.CubeNode
import io.github.sceneview.node.CylinderNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.SphereNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.rememberOnGestureListener
import ir.codeland.app.model.Region
import kotlinx.coroutines.delay
import kotlin.math.sin

/**
 * Google Filament / SceneView PBR 3D Archipelago Scene.
 * Automatically loads `assets/models/<mapNodeKey>.glb` if present, or constructs
 * PBR-shaded 3D floating islands with custom landmarks and tap-to-select gestures.
 */
@Composable
fun FilamentArchipelagoScene(
    regions: List<Region>,
    selectedRegionId: String,
    cameraResetTrigger: Int,
    onIslandTapped: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val islandCoordinates = remember {
        listOf(
            Position(-3.8f, 0.2f, 2.8f),   // 1. HTML Island
            Position(0.0f, 0.4f, 3.6f),    // 2. CSS Plains
            Position(3.8f, 0.7f, 1.8f),    // 3. JS Mountains
            Position(3.1f, 1.0f, -2.5f),   // 4. React Forest
            Position(-0.9f, 1.2f, -3.6f),  // 5. Kotlin & Android Valley
            Position(-4.2f, 0.6f, -1.4f)   // 6. Git Harbor
        )
    }

    val cameraNode = rememberCameraNode(engine) {
        position = Position(0f, 9.5f, 13.5f)
        lookAt(Position(0f, 0.4f, 0f))
    }

    val cameraManipulator = rememberCameraManipulator(
        orbitHomePosition = Position(0f, 9.5f, 13.5f),
        targetPosition = Position(0f, 0.4f, 0f)
    )

    // Map each root island node back to its regionId for 3D raycast picking
    val nodeToRegionMap = remember { mutableStateMapOf<Node, String>() }
    val islandRootNodes = remember { mutableStateMapOf<String, Pair<Node, Position>>() }

    val childNodes = rememberNodes {
        // PBR Low-Poly Ocean Floor
        val oceanMaterial = materialLoader.createColorInstance(
            color = androidx.compose.ui.graphics.Color(0xFF0C4A6E),
            metallic = 0.25f,
            roughness = 0.35f
        )
        add(
            CubeNode(
                engine = engine,
                size = Position(45f, 0.2f, 45f),
                center = Position(0f, -1.4f, 0f),
                materialInstance = oceanMaterial
            )
        )

        // Build each of the 6 Region Islands
        regions.forEachIndexed { idx, region ->
            val basePos = islandCoordinates.getOrElse(idx) { Position(idx * 2.5f, 0f, 0f) }
            val accentColor = parseComposeColor(region.accentHex)

            // Try loading optional custom .glb model from assets/models/<mapNodeKey>.glb
            val glbAssetPath = "models/${region.mapNodeKey}.glb"
            val customGlbInstance = runCatching {
                modelLoader.createModelInstance(glbAssetPath)
            }.getOrNull()

            val rootNode: Node = if (customGlbInstance != null) {
                ModelNode(
                    modelInstance = customGlbInstance,
                    scaleToUnits = 2.4f
                ).apply {
                    position = basePos
                }
            } else {
                // Procedural PBR Island + Custom Landmark
                val platformMat = materialLoader.createColorInstance(
                    color = accentColor,
                    metallic = 0.15f,
                    roughness = 0.45f
                )
                val rockMat = materialLoader.createColorInstance(
                    color = androidx.compose.ui.graphics.Color(0xFF334155),
                    metallic = 0.05f,
                    roughness = 0.85f
                )
                val goldMat = materialLoader.createColorInstance(
                    color = androidx.compose.ui.graphics.Color(0xFFFBBF24),
                    metallic = 0.7f,
                    roughness = 0.25f
                )
                val androidGreenMat = materialLoader.createColorInstance(
                    color = androidx.compose.ui.graphics.Color(0xFF3DDC84),
                    metallic = 0.2f,
                    roughness = 0.35f
                )

                CylinderNode(
                    engine = engine,
                    radius = 1.45f,
                    height = 0.36f,
                    materialInstance = platformMat
                ).apply {
                    position = basePos

                    // Rocky Under-Base
                    addChildNode(
                        CylinderNode(
                            engine = engine,
                            radius = 1.15f,
                            height = 1.2f,
                            materialInstance = rockMat
                        ).apply {
                            position = Position(0f, -0.75f, 0f)
                        }
                    )

                    // Region-specific 3D Landmark atop Island
                    when (region.id) {
                        "html_island" -> {
                            addChildNode(
                                CylinderNode(
                                    engine = engine,
                                    radius = 0.32f,
                                    height = 1.3f,
                                    materialInstance = goldMat
                                ).apply { position = Position(0f, 0.8f, 0f) }
                            )
                        }
                        "kotlin_valley" -> {
                            // Android Mascot Dome + Floating Gem
                            addChildNode(
                                SphereNode(
                                    engine = engine,
                                    radius = 0.55f,
                                    materialInstance = androidGreenMat
                                ).apply { position = Position(0f, 0.55f, 0f) }
                            )
                        }
                        else -> {
                            addChildNode(
                                CubeNode(
                                    engine = engine,
                                    size = Position(0.75f, 0.75f, 0.75f),
                                    materialInstance = goldMat
                                ).apply {
                                    position = Position(0f, 0.6f, 0f)
                                    rotation = Rotation(0f, 35f, 0f)
                                }
                            )
                        }
                    }
                }
            }

            nodeToRegionMap[rootNode] = region.id
            islandRootNodes[region.id] = rootNode to basePos
            add(rootNode)
        }
    }

    // Gentle floating bobbing animation for islands
    LaunchedEffect(regions) {
        var t = 0f
        while (true) {
            delay(16L)
            t += 0.025f
            regions.forEachIndexed { idx, region ->
                val pair = islandRootNodes[region.id] ?: return@forEachIndexed
                val (node, basePos) = pair
                val bob = sin(t * 2.0f + idx * 1.1f) * 0.12f
                node.position = Position(basePos.x, basePos.y + bob, basePos.z)
                val targetScale = if (region.id == selectedRegionId) 1.12f else 1.0f
                node.scale = Position(targetScale, targetScale, targetScale)
            }
        }
    }

    // Fly camera to selected island when pill or island is chosen
    LaunchedEffect(selectedRegionId) {
        val targetPos = islandRootNodes[selectedRegionId]?.second ?: return@LaunchedEffect
        cameraNode.position = Position(targetPos.x, targetPos.y + 4.8f, targetPos.z + 6.4f)
        cameraNode.lookAt(targetPos)
    }

    // Reset camera to full archipelago overview
    LaunchedEffect(cameraResetTrigger) {
        if (cameraResetTrigger > 0) {
            cameraNode.position = Position(0f, 9.5f, 13.5f)
            cameraNode.lookAt(Position(0f, 0.4f, 0f))
        }
    }

    Scene(
        modifier = modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        environmentLoader = environmentLoader,
        cameraNode = cameraNode,
        cameraManipulator = cameraManipulator,
        childNodes = childNodes,
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, node ->
                // Walk up parent chain to identify which 3D island was tapped
                var current: Node? = node
                while (current != null) {
                    val regionId = nodeToRegionMap[current]
                    if (regionId != null) {
                        onIslandTapped(regionId)
                        break
                    }
                    current = current.parent
                }
            }
        )
    )
}

private fun parseComposeColor(hex: String): androidx.compose.ui.graphics.Color {
    return runCatching {
        androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(androidx.compose.ui.graphics.Color(0xFF3B82F6))
}
