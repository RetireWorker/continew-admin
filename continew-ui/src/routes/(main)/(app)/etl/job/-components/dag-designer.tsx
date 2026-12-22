import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, CheckCircle2, Eye, Save, Upload } from 'lucide-react'
import {
  Background,
  Controls,
  MiniMap,
  ReactFlow,
  ReactFlowProvider,
  addEdge,
  useEdgesState,
  useNodesState,
  useReactFlow,
  type Connection,
  type Edge,
  type Node
} from '@xyflow/react'
import '@xyflow/react/dist/style.css'

import { StatusBadge } from '@/components/status-cell'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import {
  ETL_JOB_STATUS_LABELS,
  etlKeys,
  getEtlJob,
  listDagPlugins,
  previewDagConfig,
  publishEtlJob,
  updateEtlJob,
  validateDagConfig,
  type DagValidateResult,
  type EtlJobReq,
  type PluginInfo
} from '@/lib/api/etl'
import { canConnectKinds, createNodeId, deserializeDag, serializeDag, type DagGraph } from '@/lib/etl/dag'

import { DagNode } from './dag-node'
import { NodeConfigDrawer } from './node-config-drawer'

const NODE_TYPES = { SOURCE: DagNode, TRANSFORM: DagNode, SINK: DagNode }

const FALLBACK_PLUGINS: Record<string, PluginInfo[]> = {
  SOURCE: [
    { name: 'Jdbc', label: 'JDBC 数据库', kind: 'SOURCE', needsDatasource: true },
    { name: 'MySQL-CDC', label: 'MySQL CDC', kind: 'SOURCE', needsDatasource: true },
    { name: 'Oracle-CDC', label: 'Oracle CDC', kind: 'SOURCE', needsDatasource: true },
    { name: 'Postgres-CDC', label: 'PostgreSQL CDC', kind: 'SOURCE', needsDatasource: true },
    { name: 'Kafka', label: 'Kafka', kind: 'SOURCE', needsDatasource: true },
    { name: 'File', label: '文件', kind: 'SOURCE', needsDatasource: true },
    { name: 'Http', label: 'HTTP 接口', kind: 'SOURCE', needsDatasource: true }
  ],
  TRANSFORM: [
    { name: 'FieldMapper', label: '字段映射', kind: 'TRANSFORM', needsDatasource: false },
    { name: 'Filter', label: '字段过滤', kind: 'TRANSFORM', needsDatasource: false },
    { name: 'Sql', label: 'SQL 转换', kind: 'TRANSFORM', needsDatasource: false },
    { name: 'Replace', label: '值替换', kind: 'TRANSFORM', needsDatasource: false }
  ],
  SINK: [
    { name: 'Jdbc', label: 'JDBC 数据库', kind: 'SINK', needsDatasource: true },
    { name: 'Kafka', label: 'Kafka', kind: 'SINK', needsDatasource: true },
    { name: 'Console', label: '控制台', kind: 'SINK', needsDatasource: false },
    { name: 'Elasticsearch', label: 'Elasticsearch', kind: 'SINK', needsDatasource: true },
    { name: 'File', label: '文件', kind: 'SINK', needsDatasource: true }
  ]
}

const PLUGIN_GROUPS = [
  { kind: 'SOURCE', label: '数据源（Source）' },
  { kind: 'TRANSFORM', label: '转换（Transform）' },
  { kind: 'SINK', label: '目标（Sink）' }
] as const

interface DagDesignerProps {
  readonly jobId: string | number
  readonly onClose: () => void
}

export function DagDesigner(props: DagDesignerProps) {
  return (
    <ReactFlowProvider>
      <DagDesignerInner {...props} />
    </ReactFlowProvider>
  )
}

function DagDesignerInner({ jobId, onClose }: DagDesignerProps) {
  const queryClient = useQueryClient()
  const { screenToFlowPosition } = useReactFlow()
  const [nodes, setNodes, onNodesChange] = useNodesState<Node>([])
  const [edges, setEdges, onEdgesChange] = useEdgesState<Edge>([])
  const [selectedNodeId, setSelectedNodeId] = React.useState<string | null>(null)
  const [previewOpen, setPreviewOpen] = React.useState(false)
  const [previewConfig, setPreviewConfig] = React.useState('')
  const [previewErrors, setPreviewErrors] = React.useState<string[]>([])
  const [previewWarnings, setPreviewWarnings] = React.useState<string[]>([])
  const [validateResult, setValidateResult] = React.useState<DagValidateResult | null>(null)
  const [validateOpen, setValidateOpen] = React.useState(false)
  const [saving, setSaving] = React.useState(false)

  const job = useQuery({
    queryKey: etlKeys.jobDetail(jobId),
    queryFn: () => getEtlJob(jobId)
  })
  const plugins = useQuery({
    queryKey: [...etlKeys.connectorRoot(), 'dag-plugins'] as const,
    queryFn: () => listDagPlugins()
  })

  React.useEffect(() => {
    if (!job.data) return
    const graph = deserializeDag(job.data.dagJson)
    setNodes(
      graph.nodes.map(node => ({ id: node.id, type: node.type, position: node.position, data: node.data })) as Node[]
    )
    setEdges(
      graph.edges.map(edge => ({
        id: edge.id,
        source: edge.source,
        target: edge.target,
        animated: edge.animated
      })) as Edge[]
    )
  }, [job.data, setNodes, setEdges])

  const pluginGroups = React.useMemo<Record<string, PluginInfo[]>>(() => {
    const remote = plugins.data
    if (!remote || Object.keys(remote).length === 0) return FALLBACK_PLUGINS
    return {
      SOURCE: remote.SOURCE ?? FALLBACK_PLUGINS.SOURCE,
      TRANSFORM: remote.TRANSFORM ?? FALLBACK_PLUGINS.TRANSFORM,
      SINK: remote.SINK ?? FALLBACK_PLUGINS.SINK
    }
  }, [plugins.data])

  const buildGraph = React.useCallback<() => DagGraph>(
    () => ({
      nodes: nodes.map(node => ({
        id: node.id,
        type: node.type,
        position: node.position,
        data: node.data as Record<string, unknown>
      })),
      edges: edges.map(edge => ({ id: edge.id, source: edge.source, target: edge.target, animated: edge.animated }))
    }),
    [nodes, edges]
  )

  const onConnect = React.useCallback(
    (connection: Connection) => {
      const sourceKind = nodes.find(node => node.id === connection.source)?.type
      const targetKind = nodes.find(node => node.id === connection.target)?.type
      if (!canConnectKinds(sourceKind, targetKind)) {
        toast.add({ title: '不允许的连接：源→转换/汇，转换→汇', type: 'warning' })
        return
      }
      setEdges(current => addEdge({ ...connection, animated: true }, current))
    },
    [nodes, setEdges]
  )

  const onDragStart = (event: React.DragEvent, kind: string, plugin: PluginInfo) => {
    if (!event.dataTransfer) return
    event.dataTransfer.setData(
      'application/json',
      JSON.stringify({ kind, pluginName: plugin.name, label: plugin.label })
    )
    event.dataTransfer.effectAllowed = 'move'
  }

  const onDrop = (event: React.DragEvent) => {
    event.preventDefault()
    const raw = event.dataTransfer?.getData('application/json')
    if (!raw) return
    try {
      const payload = JSON.parse(raw) as { kind: string; pluginName: string; label: string }
      const position = screenToFlowPosition({ x: event.clientX, y: event.clientY })
      const node: Node = {
        id: createNodeId(),
        type: payload.kind,
        position,
        data: { label: payload.label, pluginName: payload.pluginName, kind: payload.kind, config: {} }
      }
      setNodes(current => [...current, node])
    } catch {
      // 忽略非法拖拽数据
    }
  }

  const buildJobReq = (): EtlJobReq => ({
    ...(job.data as unknown as EtlJobReq),
    dagJson: serializeDag(buildGraph()),
    editorMode: 'DAG'
  })

  const save = async () => {
    if (!job.data) return
    setSaving(true)
    try {
      await updateEtlJob(jobId, buildJobReq())
      toast.add({ title: '保存成功', type: 'success' })
      void queryClient.invalidateQueries({ queryKey: etlKeys.jobLists() })
    } finally {
      setSaving(false)
    }
  }

  const preview = async () => {
    setPreviewOpen(true)
    setPreviewConfig('')
    setPreviewErrors([])
    setPreviewWarnings([])
    try {
      const data = await previewDagConfig({ jobId, dagJson: serializeDag(buildGraph()) })
      setPreviewConfig(prettyJson(data.renderedConfig))
      setPreviewErrors(data.errors ?? [])
      setPreviewWarnings(data.warnings ?? [])
    } catch {
      setPreviewErrors(['预览渲染失败'])
    }
  }

  const validate = async () => {
    try {
      const data = await validateDagConfig(serializeDag(buildGraph()))
      setValidateResult(data)
      setValidateOpen(true)
    } catch {
      // 错误由 HTTP 层提示
    }
  }

  const publishMutation = useMutation({
    mutationFn: async () => {
      await updateEtlJob(jobId, buildJobReq())
      await publishEtlJob(jobId, {})
    },
    onSuccess: () => {
      toast.add({ title: '任务发布成功', type: 'success' })
      void queryClient.invalidateQueries({ queryKey: etlKeys.jobLists() })
      onClose()
    }
  })

  const selectedNode = nodes.find(node => node.id === selectedNodeId) ?? null
  const status = job.data?.status

  return (
    <div className="flex h-[calc(100dvh-4rem)] flex-col">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b px-4 py-2">
        <div className="flex items-center gap-3">
          <Button variant="outline" size="sm" className="gap-1" onClick={onClose}>
            <ArrowLeft />
            返回
          </Button>
          <span className="text-sm font-semibold">{job.data?.jobName ?? '加载中...'}</span>
          {status ? (
            <StatusBadge
              tone={status === 'PUBLISHED' ? 'success' : status === 'DISABLED' ? 'danger' : 'neutral'}
              label={ETL_JOB_STATUS_LABELS[status] ?? status}
            />
          ) : null}
        </div>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" className="gap-1" onClick={() => void validate()}>
            <CheckCircle2 />
            校验
          </Button>
          <Button variant="outline" size="sm" className="gap-1" onClick={() => void preview()}>
            <Eye />
            预览
          </Button>
          <Button size="sm" className="gap-1" disabled={saving} onClick={() => void save()}>
            {saving ? <Spinner /> : <Save />}
            保存
          </Button>
          <Button
            size="sm"
            variant="outline"
            className="gap-1 text-status-success-foreground"
            disabled={publishMutation.isPending}
            onClick={() => publishMutation.mutate()}
          >
            {publishMutation.isPending ? <Spinner /> : <Upload />}
            发布
          </Button>
        </div>
      </div>

      <div className="flex min-h-0 flex-1">
        <div className="w-56 shrink-0 overflow-y-auto border-r bg-background p-2">
          {PLUGIN_GROUPS.map(group => (
            <div key={group.kind} className="mb-3">
              <p className="mb-1 px-1 text-xs font-semibold text-muted-foreground">{group.label}</p>
              <div className="space-y-1">
                {(pluginGroups[group.kind] ?? []).map(plugin => (
                  <div
                    key={`${group.kind}-${plugin.name}`}
                    draggable
                    onDragStart={event => onDragStart(event, group.kind, plugin)}
                    className="flex cursor-grab items-center justify-between rounded border bg-card px-2 py-1 text-xs hover:border-primary"
                  >
                    <span className="truncate">{plugin.label}</span>
                    <span className="ml-1 shrink-0 font-mono text-[10px] text-muted-foreground">{plugin.name}</span>
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>

        <div className="relative flex-1" onDrop={onDrop} onDragOver={event => event.preventDefault()}>
          <ReactFlow
            nodes={nodes}
            edges={edges}
            nodeTypes={NODE_TYPES}
            onNodesChange={onNodesChange}
            onEdgesChange={onEdgesChange}
            onConnect={onConnect}
            onNodeClick={(_event, node) => setSelectedNodeId(node.id)}
            fitView
            proOptions={{ hideAttribution: true }}
          >
            <Background />
            <Controls />
            <MiniMap pannable zoomable />
          </ReactFlow>
          {nodes.length === 0 ? (
            <div className="pointer-events-none absolute inset-0 flex items-center justify-center text-sm text-muted-foreground">
              从左侧拖拽连接器到画布开始编排
            </div>
          ) : null}
        </div>
      </div>

      <div className="flex items-center gap-5 border-t px-4 py-1 text-xs text-muted-foreground">
        <span>节点：{nodes.length}</span>
        <span>连线：{edges.length}</span>
      </div>

      <NodeConfigDrawer
        node={selectedNode}
        graph={buildGraph()}
        open={selectedNodeId !== null}
        onClose={() => setSelectedNodeId(null)}
        onSave={(nodeId, data) => {
          setNodes(current =>
            current.map(node => (node.id === nodeId ? { ...node, data: { ...node.data, ...data } } : node))
          )
          toast.add({ title: '节点配置已更新', type: 'success' })
        }}
      />

      <Dialog open={previewOpen} onOpenChange={setPreviewOpen}>
        <DialogContent className="sm:max-w-2xl">
          <DialogHeader>
            <DialogTitle>渲染配置预览</DialogTitle>
          </DialogHeader>
          <div className="max-h-[60vh] space-y-2 overflow-auto">
            {previewErrors.length > 0 ? (
              <div className="rounded-md bg-destructive/10 p-2 text-xs text-destructive">
                {previewErrors.map((error, index) => (
                  <div key={index}>{error}</div>
                ))}
              </div>
            ) : null}
            {previewWarnings.length > 0 ? (
              <div className="rounded-md bg-status-caution/10 p-2 text-xs text-status-caution-foreground">
                {previewWarnings.map((warning, index) => (
                  <div key={index}>{warning}</div>
                ))}
              </div>
            ) : null}
            {previewConfig ? (
              <pre className="rounded-md bg-muted/50 p-3 font-mono text-xs break-all whitespace-pre-wrap">
                {previewConfig}
              </pre>
            ) : (
              <p className="py-6 text-center text-sm text-muted-foreground">暂无预览数据</p>
            )}
          </div>
        </DialogContent>
      </Dialog>

      <Dialog open={validateOpen} onOpenChange={setValidateOpen}>
        <DialogContent className="sm:max-w-lg">
          <DialogHeader>
            <DialogTitle>DAG 校验结果</DialogTitle>
          </DialogHeader>
          {validateResult ? (
            <div className="space-y-2 text-sm">
              <StatusBadge
                tone={validateResult.valid ? 'success' : 'danger'}
                label={validateResult.valid ? '校验通过' : '校验失败'}
              />
              {validateResult.errors.map((error, index) => (
                <div key={`e-${index}`} className="text-destructive">
                  ✗ {error}
                </div>
              ))}
              {validateResult.warnings.map((warning, index) => (
                <div key={`w-${index}`} className="text-status-caution-foreground">
                  ⚠ {warning}
                </div>
              ))}
              {validateResult.valid && validateResult.warnings.length === 0 ? (
                <p className="text-status-success-foreground">DAG 结构正确，无警告信息。</p>
              ) : null}
            </div>
          ) : null}
        </DialogContent>
      </Dialog>
    </div>
  )
}

function prettyJson(json: string): string {
  try {
    return JSON.stringify(JSON.parse(json), null, 2)
  } catch {
    return json
  }
}
