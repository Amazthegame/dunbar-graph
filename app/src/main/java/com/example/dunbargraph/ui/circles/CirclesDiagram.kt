package com.example.dunbargraph.ui.circles

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.dunbargraph.data.repository.DunbarPerson
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Distinct colors for relationship types
val ColorRomantic = Color(0xFFF43F5E) // Rose/Coral
val ColorKinship = Color(0xFFF59E0B)  // Warm Amber
val ColorFriend = Color(0xFF06B6D4)   // Teal/Cyan
val ColorProfessional = Color(0xFF6366F1) // Indigo

fun colorForRelationship(type: String): Color {
    return when (type) {
        "ROMANTIC_PARTNER" -> ColorRomantic
        "KINSHIP_FAMILY" -> ColorKinship
        "CHOSEN_FRIEND" -> ColorFriend
        "PROFESSIONAL_FUNCTIONAL" -> ColorProfessional
        else -> Color.Gray
    }
}

enum class NodeShapeType {
    DIAMOND, // Romantic
    SHIELD,  // Kinship
    CIRCLE,  // Friend
    SQUARE   // Professional
}

fun shapeForRelationship(type: String): NodeShapeType {
    return when (type) {
        "ROMANTIC_PARTNER" -> NodeShapeType.DIAMOND
        "KINSHIP_FAMILY" -> NodeShapeType.SHIELD
        "CHOSEN_FRIEND" -> NodeShapeType.CIRCLE
        "PROFESSIONAL_FUNCTIONAL" -> NodeShapeType.SQUARE
        else -> NodeShapeType.CIRCLE
    }
}

@Composable
fun CirclesDiagram(
    nodes: List<CircleNodeUiModel>,
    simulationDaysOffset: Int,
    onSimulationOffsetChanged: (Int) -> Unit,
    onResetSimulation: () -> Unit,
    onNodeClicked: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Infinite pulsing halo for DRIFT_ALERT nodes
    val infiniteTransition = rememberInfiniteTransition(label = "drift_halo")
    val haloPulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 0.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_alpha"
    )
    val haloPulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_scale"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("circles_diagram_view")
    ) {
        // Simulation Banner if active
        if (simulationDaysOffset > 0) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.HourglassTop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                "Simulation Mode: +$simulationDaysOffset days",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                "In-memory evaluation only. Zero database writes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    FilledTonalButton(
                        onClick = onResetSimulation,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset", style = MaterialTheme.typography.labelSmall, softWrap = false)
                    }
                }
            }
        }

        // Concentric Circles Canvas Area with Pinch-to-Zoom & Pan
        var zoom by remember { mutableFloatStateOf(1f) }
        var panOffset by remember { mutableStateOf(Offset.Zero) }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            zoom = 1f
                            panOffset = Offset.Zero
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        val newZoom = (zoom * gestureZoom).coerceIn(1f, 3f)
                        val maxPanX = (size.width * (newZoom - 1f)) / 2f
                        val maxPanY = (size.height * (newZoom - 1f)) / 2f
                        val newPanX = (panOffset.x + pan.x).coerceIn(-maxPanX, maxPanX)
                        val newPanY = (panOffset.y + pan.y).coerceIn(-maxPanY, maxPanY)

                        zoom = newZoom
                        panOffset = Offset(newPanX, newPanY)
                    }
                }
        ) {
            val widthPx = constraints.maxWidth.toFloat()
            val heightPx = constraints.maxHeight.toFloat()
            val centerPx = Offset(widthPx / 2f, heightPx / 2f)
            val maxRadiusPx = min(widthPx, heightPx) / 2f * 0.84f

            val density = LocalDensity.current
            val nodeSizeDp = 32.dp
            val nodeSizePx = with(density) { nodeSizeDp.toPx() }

            val relaxedAngles = remember(nodes, maxRadiusPx, nodeSizePx) {
                CirclesGeometry.computeRelaxedAngles(nodes, maxRadiusPx = maxRadiusPx, nodeSizePx = nodeSizePx)
            }

            val dashedCircleStroke = remember {
                Stroke(
                    width = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
                )
            }
            val onSurfaceColor = MaterialTheme.colorScheme.onSurface

            // Transformed diagram container
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            ) {
                // 1. Draw concentric dashed ring boundaries
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val ringRadii = listOf(0.30f to "5", 0.50f to "15", 0.70f to "50", 0.90f to "150", 1.00f to "Outer")

                    for ((fraction, _) in ringRadii) {
                        val r = maxRadiusPx * fraction
                        drawCircle(
                            color = onSurfaceColor.copy(alpha = 0.15f),
                            radius = r,
                            center = centerPx,
                            style = dashedCircleStroke
                        )
                    }
                }

                // 2. Ring Labels BEHIND nodes (z-order), smaller, ~60% alpha, counter-scaled by 1/zoom
                val density = LocalDensity.current
                val ringLabels = listOf(0.24f to "Ring 5", 0.40f to "Ring 15", 0.60f to "Ring 50", 0.80f to "Ring 150")
                for ((fraction, label) in ringLabels) {
                    val yOffsetDp = with(density) { (centerPx.y - maxRadiusPx * fraction).toDp() }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = yOffsetDp - 7.dp)
                            .graphicsLayer {
                                val counterScale = if (zoom > 0f) 1f / zoom else 1f
                                scaleX = counterScale
                                scaleY = counterScale
                            }
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.60f),
                                RoundedCornerShape(3.dp)
                            )
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.60f)
                        )
                    }
                }

                // 3. Center "You" Avatar (shrunk to 28dp)
                val youSizeDp = 28.dp
                val youHalfSizePx = with(density) { (youSizeDp / 2).toPx() }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset {
                            IntOffset(
                                (centerPx.x - youHalfSizePx).toInt(),
                                (centerPx.y - youHalfSizePx).toInt()
                            )
                        }
                        .graphicsLayer {
                            val counterScale = if (zoom > 0f) 1f / zoom else 1f
                            scaleX = counterScale
                            scaleY = counterScale
                        }
                        .size(youSizeDp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "You (center)",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            "YOU",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                // 4. Fluid Animated Node Composables (shrunk to 32dp)
                val nodeSizeDp = 32.dp
                val nodeHalfSizePx = with(density) { (nodeSizeDp / 2).toPx() }

                val dashedAmberOutline = remember {
                    Stroke(
                        width = 2.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )
                }

                nodes.forEach { node ->
                    // Uses displayRing for radius and angle
                    val targetRadiusNorm = CirclesGeometry.radialPosition(node.displayRing, node.driftRatio)
                    val targetAngle = (relaxedAngles[node.nodeId] ?: 0.0)

                    // Spring animated radius across ring boundaries
                    val animatedRadiusNorm by animateFloatAsState(
                        targetValue = targetRadiusNorm.toFloat(),
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow
                        ),
                        label = "radius_${node.nodeId}"
                    )

                    // Spring animated angle
                    val animatedAngle by animateFloatAsState(
                        targetValue = targetAngle.toFloat(),
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessLow
                        ),
                        label = "angle_${node.nodeId}"
                    )

                    val (xPx, yPx) = CirclesGeometry.polarToPoint(
                        centerX = centerPx.x,
                        centerY = centerPx.y,
                        radiusNorm = animatedRadiusNorm.toDouble(),
                        angleRad = animatedAngle.toDouble(),
                        maxRadiusPx = maxRadiusPx
                    )

                    val isDriftAlert = node.driftState == "DRIFT_ALERT"
                    val isDecay = node.driftState == "DECAY"
                    val relationshipColor = colorForRelationship(node.relationshipType)
                    val shapeType = shapeForRelationship(node.relationshipType)

                    val contentDesc = when {
                        isDecay -> "Decay, projected to ring ${node.displayRing ?: "Outer"}"
                        isDriftAlert -> "${node.initials}, Ring ${node.displayRing ?: "Outer"}, Drift Alert"
                        else -> "${node.initials}, Ring ${node.displayRing ?: "Outer"}, ${node.driftState}"
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset {
                                IntOffset(
                                    (xPx - nodeHalfSizePx).toInt(),
                                    (yPx - nodeHalfSizePx).toInt()
                                )
                            }
                            .graphicsLayer {
                                val counterScale = if (zoom > 0f) 1f / zoom else 1f
                                scaleX = counterScale
                                scaleY = counterScale
                            }
                            .size(nodeSizeDp)
                            .semantics { contentDescription = contentDesc }
                            .clickable {
                                onNodeClicked(node.nodeId)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Pulsing red halo for DRIFT_ALERT
                        if (isDriftAlert) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawCircle(
                                    color = Color.Red.copy(alpha = haloPulseAlpha),
                                    radius = size.minDimension / 2f * haloPulseScale,
                                    style = Stroke(width = 2.5.dp.toPx())
                                )
                            }
                        }

                        // Distinct non-red marker for DECAY: static dashed amber outline (no pulse)
                        if (isDecay) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawCircle(
                                    color = Color(0xFFF59E0B), // Warm amber
                                    radius = size.minDimension / 2f + 3.dp.toPx(),
                                    style = dashedAmberOutline
                                )
                            }
                        }

                        // Node Shape Drawing
                        Canvas(modifier = Modifier.size(28.dp)) {
                            drawNodeShape(shapeType, relationshipColor)
                        }

                        // Initials
                        Text(
                            text = node.initials,
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Legend placed above the debug simulation slider so both are completely visible
        CirclesLegend(modifier = Modifier.padding(bottom = 2.dp))

        // Demo Slider (debug builds only)
        if (BuildConfig.DEBUG) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Simulate Time: +$simulationDaysOffset days",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Simulate relationship drift",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Slider(
                        value = simulationDaysOffset.toFloat(),
                        onValueChange = { onSimulationOffsetChanged(it.toInt()) },
                        valueRange = 0f..180f,
                        steps = 17,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawNodeShape(shape: NodeShapeType, color: Color) {
    val w = size.width
    val h = size.height

    when (shape) {
        NodeShapeType.CIRCLE -> {
            drawCircle(color = color, radius = min(w, h) / 2f)
            drawCircle(color = Color.White.copy(alpha = 0.35f), radius = min(w, h) / 2f, style = Stroke(2f))
        }
        NodeShapeType.DIAMOND -> {
            val path = Path().apply {
                moveTo(w / 2f, 0f)
                lineTo(w, h / 2f)
                lineTo(w / 2f, h)
                lineTo(0f, h / 2f)
                close()
            }
            drawPath(path, color = color)
            drawPath(path, color = Color.White.copy(alpha = 0.35f), style = Stroke(2f))
        }
        NodeShapeType.SHIELD -> {
            val path = Path().apply {
                moveTo(w / 2f, 0f)
                lineTo(w, h * 0.35f)
                lineTo(w * 0.8f, h)
                lineTo(w * 0.2f, h)
                lineTo(0f, h * 0.35f)
                close()
            }
            drawPath(path, color = color)
            drawPath(path, color = Color.White.copy(alpha = 0.35f), style = Stroke(2f))
        }
        NodeShapeType.SQUARE -> {
            val path = Path().apply {
                val r = 6f
                moveTo(r, 0f)
                lineTo(w - r, 0f)
                quadraticTo(w, 0f, w, r)
                lineTo(w, h - r)
                quadraticTo(w, h, w - r, h)
                lineTo(r, h)
                quadraticTo(0f, h, 0f, h - r)
                lineTo(0f, r)
                quadraticTo(0f, 0f, r, 0f)
                close()
            }
            drawPath(path, color = color)
            drawPath(path, color = Color.White.copy(alpha = 0.35f), style = Stroke(2f))
        }
    }
}

@Composable
fun CirclesLegend(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendItem(color = ColorRomantic, shape = NodeShapeType.DIAMOND, label = "Romantic")
        LegendItem(color = ColorKinship, shape = NodeShapeType.SHIELD, label = "Kin")
        LegendItem(color = ColorFriend, shape = NodeShapeType.CIRCLE, label = "Friend")
        LegendItem(color = ColorProfessional, shape = NodeShapeType.SQUARE, label = "Pro")
    }
}

@Composable
private fun LegendItem(color: Color, shape: NodeShapeType, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Canvas(modifier = Modifier.size(12.dp)) {
            drawNodeShape(shape, color)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
