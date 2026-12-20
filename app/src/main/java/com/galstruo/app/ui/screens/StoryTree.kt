package com.galstruo.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.Radius

internal data class StoryNode(val id: String, val parent: String?, val title: String, val subtitle: String, val time: Long)
internal data class Branch(val node: StoryNode, val depth: Int, val rails: Set<Int>, val last: Boolean, val children: Boolean)

// 从旧版手账或外部备份恢复的孤立节点、循环引用不应卡住绘制。
internal fun branchRows(input: List<StoryNode>): List<Branch> {
    val nodes = input.distinctBy { it.id }.sortedBy { it.time }
    val ids = nodes.mapTo(hashSetOf()) { it.id }
    val byParent = nodes.groupBy { it.parent?.takeIf(ids::contains) }
    val seen = hashSetOf<String>()
    val result = mutableListOf<Branch>()
    val pending = ArrayDeque<Branch>()
    fun addGroup(children: List<StoryNode>, depth: Int, rails: Set<Int>) {
        for (i in children.indices.reversed()) pending.addLast(Branch(children[i],depth,rails,i==children.lastIndex,children[i].id in byParent))
    }
    addGroup(byParent[null].orEmpty(),0, emptySet())
    for (seed in nodes) {
        if (pending.isEmpty() && seed.id !in seen) addGroup(listOf(seed),0, emptySet())
        while (pending.isNotEmpty()) {
            val row = pending.removeLast()
            if (!seen.add(row.node.id)) continue
            result += row
            val rails = if (row.last || row.depth==0 || row.depth>=5) row.rails else row.rails + (row.depth-1)
            addGroup(byParent[row.node.id].orEmpty(),row.depth+1,rails)
        }
    }
    return result
}

@Composable
internal fun BranchRow(row: Branch, current: Boolean, action: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val depth = row.depth.coerceAtMost(5)
    val ink = if (current) c.primary else c.outline
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width((depth*14+22).dp).fillMaxHeight()) {
            val x = size.width - 11.dp.toPx()
            val y = size.height / 2
            fun line(ax: Float, ay: Float, bx: Float, by: Float) =
                drawLine(c.outlineVariant, androidx.compose.ui.geometry.Offset(ax,ay),
                    androidx.compose.ui.geometry.Offset(bx,by),2.dp.toPx())
            for (level in row.rails) {
                val left = (level*14+11).dp.toPx()
                line(left,0f,left,size.height)
            }
            if (depth>0) {
                val parentX = x - 14.dp.toPx()
                line(parentX,0f,parentX,if (row.last) y else size.height)
                line(parentX,y,x,y)
            }
            if (row.children) line(x,y,x,size.height)
            if (current) drawCircle(c.primaryContainer,10.dp.toPx(),androidx.compose.ui.geometry.Offset(x,y))
            drawCircle(ink,5.dp.toPx(),androidx.compose.ui.geometry.Offset(x,y))
        }
        Surface(onClick=action, modifier = Modifier.weight(1f).padding(vertical = 3.dp),
            shape=Radius.continuous(16.dp),color=if(current)c.primaryContainer else c.surfaceContainerLow) {
            Column(Modifier.padding(horizontal=14.dp, vertical=10.dp)) {
                Text(row.node.title, style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text((if (current) "当前 · " else "") + row.node.subtitle,
                    style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant)
            }
        }
    }
}