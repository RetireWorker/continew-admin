/** DAG 画布与后端 `dagJson` 之间的纯函数，画布组件只负责交互。 */

export interface DagPoint {
  x: number
  y: number
}

/** 画布节点：`data` 承载业务字段，`type` 决定自定义节点组件。 */
export interface DagNodeLike {
  id: string
  type?: string
  position: DagPoint
  data: Record<string, unknown>
}

export interface DagEdgeLike {
  id: string
  source: string
  target: string
  animated?: boolean
  sourceHandle?: string | null
  targetHandle?: string | null
}

export interface DagGraph {
  nodes: DagNodeLike[]
  edges: DagEdgeLike[]
}

const EMPTY_GRAPH: DagGraph = { nodes: [], edges: [] }

let nodeSequence = 0

/** 节点 ID 只要求画布内唯一，时间戳加序号即可。 */
export function createNodeId(): string {
  nodeSequence += 1
  return `node_${Date.now()}_${nodeSequence}`
}

/**
 * 序列化为后端可读的 `dagJson`。
 *
 * 渲染器读节点顶层的 `kind`/`pluginName`/`datasourceId` 等字段，所以把 `data` 摊到顶层，
 * 同时保留 `id`/`type`/`position` 供画布回显。
 */
export function serializeDag(graph: DagGraph): string {
  return JSON.stringify({
    nodes: graph.nodes.map(node => ({
      id: node.id,
      type: node.type,
      kind: (node.data.kind as string | undefined) ?? node.type ?? '',
      ...node.data,
      position: node.position
    })),
    edges: graph.edges.map(edge => ({
      id: edge.id,
      source: edge.source,
      target: edge.target,
      animated: edge.animated
    }))
  })
}

/**
 * 解析 `dagJson`，兼容两种历史格式：
 * 1. 画布原生格式（节点已有 `data` 对象）；
 * 2. 后端扁平格式（业务字段在顶层），此时用 `kind` 补全 `type`。
 */
export function deserializeDag(dagJson?: string | null): DagGraph {
  if (!dagJson || !dagJson.trim()) {
    return EMPTY_GRAPH
  }

  let parsed: unknown
  try {
    parsed = JSON.parse(dagJson)
  } catch {
    return EMPTY_GRAPH
  }

  if (!parsed || typeof parsed !== 'object') {
    return EMPTY_GRAPH
  }

  const record = parsed as { nodes?: unknown; edges?: unknown }
  const rawNodes = Array.isArray(record.nodes) ? record.nodes : []
  const rawEdges = Array.isArray(record.edges) ? record.edges : []

  const nodes = rawNodes.flatMap<DagNodeLike>(item => {
    if (!item || typeof item !== 'object') return []
    const node = item as Record<string, unknown>
    const id = typeof node.id === 'string' ? node.id : String(node.id ?? '')
    if (!id) return []
    const position = readPosition(node.position)
    if (node.data && typeof node.data === 'object') {
      const data = node.data as Record<string, unknown>
      const type = typeof node.type === 'string' && node.type ? node.type : (data.kind as string | undefined)
      return [{ id, type, position, data: { ...data, kind: (data.kind as string | undefined) ?? type ?? '' } }]
    }

    const data: Record<string, unknown> = {}
    for (const [key, value] of Object.entries(node)) {
      if (key === 'id' || key === 'type' || key === 'kind' || key === 'position' || key === 'data') continue
      data[key] = value
    }
    const type = node.type
    const kind = node.kind
    const nodeType = (typeof type === 'string' && type ? type : undefined) ?? (typeof kind === 'string' ? kind : '')
    return [{ id, type: nodeType, position, data: { ...data, kind: (kind as string | undefined) ?? nodeType } }]
  })

  const edges = rawEdges.flatMap<DagEdgeLike>(item => {
    if (!item || typeof item !== 'object') return []
    const edge = item as Record<string, unknown>
    if (typeof edge.source !== 'string' || typeof edge.target !== 'string') return []
    return [
      {
        id: typeof edge.id === 'string' ? edge.id : `${edge.source}->${edge.target}`,
        source: edge.source,
        target: edge.target,
        animated: typeof edge.animated === 'boolean' ? edge.animated : undefined
      }
    ]
  })

  return { nodes, edges }
}

function readPosition(value: unknown): DagPoint {
  if (value && typeof value === 'object') {
    const point = value as { x?: unknown; y?: unknown }
    if (typeof point.x === 'number' && typeof point.y === 'number') {
      return { x: point.x, y: point.y }
    }
  }
  return { x: 0, y: 0 }
}

/**
 * 连线方向：Source → Transform → Sink。
 *
 * 与源画布一致：同类型节点不可互连（含 Transform → Transform）、Sink 无输出、Source 无输入。
 */
export function canConnectKinds(sourceKind?: string, targetKind?: string): boolean {
  if (!sourceKind || !targetKind || sourceKind === targetKind) return false

  const allowed: Record<string, readonly string[]> = {
    SOURCE: ['TRANSFORM', 'SINK'],
    TRANSFORM: ['SINK'],
    SINK: []
  }

  return (allowed[sourceKind] ?? []).includes(targetKind)
}

/** 沿连线向上游广度优先找最近的指定类型节点。 */
export function findUpstreamNode(graph: DagGraph, nodeId: string, kind: string): DagNodeLike | undefined {
  return findLinkedNode(graph, nodeId, kind, 'upstream')
}

/** 沿连线向下游广度优先找最近的指定类型节点。 */
export function findDownstreamNode(graph: DagGraph, nodeId: string, kind: string): DagNodeLike | undefined {
  return findLinkedNode(graph, nodeId, kind, 'downstream')
}

function findLinkedNode(
  graph: DagGraph,
  nodeId: string,
  kind: string,
  direction: 'upstream' | 'downstream'
): DagNodeLike | undefined {
  const visited = new Set([nodeId])
  const queue = [nodeId]

  while (queue.length > 0) {
    const current = queue.shift()
    if (current === undefined) break

    for (const edge of graph.edges) {
      const linkedId =
        direction === 'upstream'
          ? edge.target === current
            ? edge.source
            : null
          : edge.source === current
            ? edge.target
            : null
      if (!linkedId || visited.has(linkedId)) continue
      visited.add(linkedId)

      const node = graph.nodes.find(item => item.id === linkedId)
      if (node?.type === kind) return node
      queue.push(linkedId)
    }
  }

  return undefined
}

/** 剔除悬空连线（端点节点已被删除），避免画布渲染引用不存在的节点。 */
export function pruneDanglingEdges(graph: DagGraph): DagGraph {
  const ids = new Set(graph.nodes.map(node => node.id))
  return { nodes: graph.nodes, edges: graph.edges.filter(edge => ids.has(edge.source) && ids.has(edge.target)) }
}
