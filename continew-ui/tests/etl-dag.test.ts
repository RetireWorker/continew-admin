import { describe, expect, it } from 'vitest'

import {
  canConnectKinds,
  deserializeDag,
  findDownstreamNode,
  findUpstreamNode,
  pruneDanglingEdges,
  serializeDag,
  type DagGraph
} from '@/lib/etl/dag'

const graph: DagGraph = {
  nodes: [
    { id: 's1', type: 'SOURCE', position: { x: 0, y: 0 }, data: { kind: 'SOURCE', pluginName: 'Jdbc', label: '源' } },
    {
      id: 't1',
      type: 'TRANSFORM',
      position: { x: 200, y: 0 },
      data: { kind: 'TRANSFORM', pluginName: 'Sql', label: '转换' }
    },
    { id: 'k1', type: 'SINK', position: { x: 400, y: 0 }, data: { kind: 'SINK', pluginName: 'Jdbc', label: '目标' } }
  ],
  edges: [
    { id: 'e1', source: 's1', target: 't1' },
    { id: 'e2', source: 't1', target: 'k1' }
  ]
}

describe('DAG 序列化', () => {
  it('把 data 摊到节点顶层，并保留 id/type/position', () => {
    const parsed = JSON.parse(serializeDag(graph))

    expect(parsed.nodes[0]).toMatchObject({
      id: 's1',
      type: 'SOURCE',
      kind: 'SOURCE',
      pluginName: 'Jdbc',
      position: { x: 0, y: 0 }
    })
    expect(parsed.edges).toEqual([
      { id: 'e1', source: 's1', target: 't1' },
      { id: 'e2', source: 't1', target: 'k1' }
    ])
  })

  it('解析后端扁平格式，用 kind 补全节点类型', () => {
    const flat = JSON.stringify({
      nodes: [{ id: 'n1', kind: 'SOURCE', pluginName: 'Kafka', datasourceId: 7, position: { x: 1, y: 2 } }],
      edges: []
    })

    const result = deserializeDag(flat)

    expect(result.nodes[0].type).toBe('SOURCE')
    expect(result.nodes[0].data).toMatchObject({ kind: 'SOURCE', pluginName: 'Kafka', datasourceId: 7 })
  })

  it('非法 JSON 与空值都落到空图', () => {
    expect(deserializeDag('not json')).toEqual({ nodes: [], edges: [] })
    expect(deserializeDag('')).toEqual({ nodes: [], edges: [] })
  })
})

describe('DAG 连线规则', () => {
  it('只允许 Source→Transform/Sink 与 Transform→Sink，同类型互连一律拒绝', () => {
    expect(canConnectKinds('SOURCE', 'TRANSFORM')).toBe(true)
    expect(canConnectKinds('SOURCE', 'SINK')).toBe(true)
    expect(canConnectKinds('TRANSFORM', 'SINK')).toBe(true)
    expect(canConnectKinds('TRANSFORM', 'TRANSFORM')).toBe(false)
    expect(canConnectKinds('SOURCE', 'SOURCE')).toBe(false)
    expect(canConnectKinds('SINK', 'SINK')).toBe(false)
    expect(canConnectKinds('SINK', 'TRANSFORM')).toBe(false)
    expect(canConnectKinds('TRANSFORM', 'SOURCE')).toBe(false)
  })

  it('沿链路找到最近的上下游节点', () => {
    expect(findUpstreamNode(graph, 't1', 'SOURCE')?.id).toBe('s1')
    expect(findDownstreamNode(graph, 't1', 'SINK')?.id).toBe('k1')
    expect(findUpstreamNode(graph, 's1', 'SOURCE')).toBeUndefined()
  })

  it('无下游连线时返回 undefined，不会绕回自身', () => {
    const isolated: DagGraph = { nodes: graph.nodes, edges: [{ id: 'e', source: 's1', target: 'k1' }] }
    expect(findDownstreamNode(isolated, 'k1', 'SINK')).toBeUndefined()
  })
})

describe('剔除悬空连线', () => {
  it('删掉端点不存在的边', () => {
    const pruned = pruneDanglingEdges({ nodes: [graph.nodes[0]], edges: graph.edges })
    expect(pruned.edges).toEqual([])
  })
})
