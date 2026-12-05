import * as React from 'react'

import { useBlocker } from '@tanstack/react-router'
import { TriangleAlert } from 'lucide-react'

import { cn } from 'cn'

import { QueryState } from '@/components/query-state'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogMedia,
  AlertDialogTitle
} from '@/components/ui/alert-dialog'
import { Skeleton } from '@/components/ui/skeleton'
import { toast } from '@/components/ui/toast'
import { launchGoview, type GoviewLaunchResp, type GoviewLaunchScope } from '@/lib/api/goview'
import { API_BASE_URL } from '@/lib/http'
import {
  buildGoviewInit,
  buildGoviewPreviewUrl,
  buildGoviewSrc,
  GOVIEW_CHILD_MESSAGES,
  GOVIEW_PARENT_MESSAGES,
  goviewBaseFromEnv,
  goviewOriginOf,
  isGoviewMessage,
  joinUrl,
  parseGoviewMessage,
  type GoviewMode
} from '@/lib/goview-bridge'
import { useAuthStore } from '@/stores/auth/auth-provider'

/**
 * Renewal budget for one mounted frame.
 *
 * A refreshed token gets no positive acknowledgement from the designer, so the bridge cannot tell a
 * working renewal from one the runtime rejects again. Capping the total (rather than resetting it on
 * every `GOVIEW_READY`) is what stops a rejected token from becoming a launch loop; the error state
 * then offers a manual reload, which starts with a fresh budget.
 */
const MAX_AUTH_RENEWALS = 1

/** The designer must complete the handshake within this window; past it, its deployment is treated as down. */
const HANDSHAKE_TIMEOUT_MS = 20_000

/** Runtime prefix the iframe calls with its own token. A browser-facing path, not a Java context path. */
const RUNTIME_PATH = '/goview/runtime'

/** `allow-top-navigation` is deliberately absent: the designer may not redirect Admin. */
const SANDBOX = 'allow-scripts allow-same-origin allow-forms allow-downloads allow-popups'

/**
 * Bridge lifecycle.
 *
 * The iframe only exists once a token is in hand (`loading` onward), which removes the race where the
 * designer greeted us before the launch response landed. `failed` is terminal until a reload.
 */
type FrameState =
  | { phase: 'launching' }
  | { phase: 'loading'; launch: GoviewLaunchResp }
  | { phase: 'live'; launch: GoviewLaunchResp }
  | { phase: 'failed'; title: string }

interface GoviewFrameProps {
  readonly mode: GoviewMode
  /** Explicit token scope; omit to let the backend derive it from `mode`. */
  readonly scope?: GoviewLaunchScope
  readonly projectId: string | number
  /** Overrides `VITE_GOVIEW_URL`; both a root-relative and an absolute base are accepted. */
  readonly base?: string
  readonly className?: string
}

/**
 * Hosts one GoView screen and runs the parent half of the postMessage bridge.
 *
 * The Admin session is exchanged for a short-lived GoView token by `POST /goview/admin/launch`, and
 * that token only travels through `GOVIEW_INIT` / `GOVIEW_TOKEN` to the frame this component created —
 * never into the iframe URL, storage, or a log line. Every message from the frame is believed only
 * when both its origin and its window match (see `@/lib/goview-bridge`); the unsaved-work guard lives
 * here because it needs the router's blocker.
 *
 * `allow-same-origin` next to `allow-scripts` only holds because the embedded document is this
 * project's own GoView build: a same-origin deployment of it can reach this page's DOM. Pointing
 * `VITE_GOVIEW_URL` at a third party is not a supported deployment.
 */
export function GoviewFrame({ mode, scope, projectId, base, className }: GoviewFrameProps) {
  const goviewBase = goviewBaseFromEnv(base ?? import.meta.env.VITE_GOVIEW_URL)
  const goviewOrigin = goviewOriginOf(goviewBase, window.location.origin)
  const apiBase = joinUrl(API_BASE_URL, RUNTIME_PATH)
  const src = buildGoviewSrc(goviewBase, mode, projectId)

  const iframeRef = React.useRef<HTMLIFrameElement>(null)
  const renewalsRef = React.useRef(0)
  /** Bumped by the retry button: a new iframe key means a new browsing context, so no stale document. */
  const [reloadNonce, setReloadNonce] = React.useState(0)
  const [state, setState] = React.useState<FrameState>({ phase: 'launching' })
  // A ref rather than state: nothing on screen renders from the dirty flag, and re-rendering on each
  // report from the designer would re-register the blocker.
  const dirtyRef = React.useRef(false)

  const authStatus = useAuthStore(state => state.status)

  const markDirty = React.useCallback((dirty: boolean) => {
    dirtyRef.current = dirty
  }, [])

  const post = React.useCallback(
    (message: Record<string, unknown>) => {
      const target = iframeRef.current?.contentWindow

      // No origin to address means no post: `targetOrigin` is never `'*'`.
      if (!target || goviewOrigin === null) {
        return
      }

      target.postMessage(message, goviewOrigin)
    },
    [goviewOrigin]
  )

  // Exchange the Admin session for a GoView token, then either mount the iframe or swap the token.
  React.useEffect(() => {
    if (goviewOrigin === null) {
      setState({ phase: 'failed', title: '报表地址配置无效，请检查 VITE_GOVIEW_URL' })
      return
    }

    let cancelled = false
    renewalsRef.current = 0
    dirtyRef.current = false
    setState({ phase: 'launching' })

    void (async () => {
      try {
        const launch = await launchGoview({ mode, scope, projectId })

        if (!cancelled) {
          setState({ phase: 'loading', launch })
        }
      } catch (error) {
        if (cancelled) {
          return
        }

        // The HTTP layer already toasted a network failure; an expired Admin session also redirects
        // to the login page, so this state is mostly what is visible while that navigation lands.
        setState({
          phase: 'failed',
          title: error instanceof Error && error.message ? error.message : '报表打开失败，请重试'
        })
      }
    })()

    return () => {
      cancelled = true
    }
  }, [goviewOrigin, mode, scope, projectId, reloadNonce])

  // A frame that never greets us is a deployment that is down, not a slow render: answer with a
  // retryable state instead of an empty box.
  React.useEffect(() => {
    if (state.phase !== 'loading') {
      return
    }

    const timer = setTimeout(
      () => setState({ phase: 'failed', title: '报表服务未响应，请确认 GoView 已部署' }),
      HANDSHAKE_TIMEOUT_MS
    )
    return () => clearTimeout(timer)
  }, [state.phase])

  React.useEffect(() => {
    const onMessage = (event: MessageEvent) => {
      // The comparison target is the frame's own window, not the element: an element is never the
      // `source` of a message, so matching the element would silently drop every handshake.
      if (!isGoviewMessage(event, { origin: goviewOrigin, source: iframeRef.current?.contentWindow ?? null })) {
        return
      }

      const message = parseGoviewMessage(event.data)
      if (!message) {
        return
      }

      switch (message.type) {
        case GOVIEW_CHILD_MESSAGES.ready: {
          if (state.phase !== 'loading' && state.phase !== 'live') {
            return
          }

          const { launch } = state
          setState({ phase: 'live', launch })
          post(
            buildGoviewInit({
              token: launch.token,
              tenantId: String(launch.tenantId ?? ''),
              userId: String(launch.userId ?? ''),
              mode: launch.mode ?? mode,
              projectId: launch.projectId ?? projectId,
              apiBase
            })
          )
          break
        }
        case GOVIEW_CHILD_MESSAGES.authExpired: {
          if (state.phase === 'failed') {
            return
          }

          if (renewalsRef.current >= MAX_AUTH_RENEWALS) {
            setState({ phase: 'failed', title: '会话已失效，请刷新页面后重试' })
            return
          }

          renewalsRef.current += 1
          void (async () => {
            try {
              const launch = await launchGoview({ mode, scope, projectId })
              // The designer stays mounted: swap the token in place so its document, and the draft it
              // holds, survive. A frame that reloaded instead sends `GOVIEW_READY` next.
              setState({ phase: 'live', launch })
              post({ type: GOVIEW_PARENT_MESSAGES.token, token: launch.token })
            } catch {
              setState({ phase: 'failed', title: '会话已失效，请刷新页面后重试' })
            }
          })()
          break
        }
        case GOVIEW_CHILD_MESSAGES.dirty:
          markDirty(message.dirty)
          break
        case GOVIEW_CHILD_MESSAGES.saved:
          markDirty(false)
          break
        case GOVIEW_CHILD_MESSAGES.error:
          toast.add({ title: message.message || '报表加载失败', type: 'error' })
          break
        case GOVIEW_CHILD_MESSAGES.preview: {
          // A separate Admin page in `view` mode keeps this designer mounted and its draft intact.
          // `noopener` as a feature string makes window.open return null even on success, so sever
          // the opener manually after detecting a real block instead.
          const popup = window.open(
            buildGoviewPreviewUrl(message.projectId, mode === 'design' ? 'draft' : undefined),
            '_blank'
          )
          if (!popup) {
            toast.add({ title: '预览窗口被浏览器拦截，请允许弹窗', type: 'error' })
            break
          }
          popup.opener = null
          break
        }
      }
    }

    window.addEventListener('message', onMessage)
    return () => window.removeEventListener('message', onMessage)
  }, [apiBase, goviewOrigin, markDirty, mode, post, projectId, scope, state])

  // Once the Admin session is gone, the frame must stop holding a usable token: tell it to drop the
  // in-memory copy and take the screen down with it.
  const isSignedOut = authStatus === 'anonymous'
  React.useEffect(() => {
    if (!isSignedOut) {
      return
    }

    post({ type: GOVIEW_PARENT_MESSAGES.logout })
    setState({ phase: 'failed', title: '登录状态已失效，请重新登录' })
  }, [isSignedOut, post])

  const hasFrame = state.phase === 'loading' || state.phase === 'live'

  // Only a mounted designer can hold unsaved work: after a failure (or before the first token) the
  // document is gone, so its dirty flag must not keep blocking navigation.
  const shouldBlock = React.useCallback(() => dirtyRef.current, [])
  const enableBeforeUnload = React.useCallback(() => dirtyRef.current, [])
  const blocker = useBlocker({
    shouldBlockFn: shouldBlock,
    enableBeforeUnload,
    disabled: !hasFrame,
    withResolver: true
  })

  return (
    <div className={cn('relative flex min-h-0 flex-1 flex-col', className)}>
      {state.phase === 'failed' ? (
        <QueryState
          state="error"
          title={state.title}
          onRetry={() => setReloadNonce(value => value + 1)}
          className="flex-1"
        />
      ) : null}

      {state.phase === 'launching' ? <FrameSkeleton /> : null}

      {hasFrame ? (
        <>
          <iframe
            // A new key per project (and per manual reload) guarantees the previous document, and the
            // token inside it, cannot outlive the screen that asked for it.
            key={`${mode}:${scope ?? 'auto'}:${projectId}:${reloadNonce}`}
            ref={iframeRef}
            title={mode === 'design' ? '报表设计器' : '报表预览'}
            src={src}
            sandbox={SANDBOX}
            allowFullScreen
            className="size-full min-h-0 flex-1 border-0 bg-background"
          />
          {state.phase === 'loading' ? <FrameSkeleton className="absolute inset-0" /> : null}
        </>
      ) : null}

      <AlertDialog
        open={blocker.status === 'blocked'}
        // Dismissing the dialog (Escape, or its close button) means "stay and keep editing": the
        // pending navigation is cancelled, and only 放弃修改 proceeds.
        onOpenChange={nextOpen => {
          if (!nextOpen) {
            blocker.reset?.()
          }
        }}
      >
        <AlertDialogContent size="sm">
          <AlertDialogHeader>
            <AlertDialogMedia className="bg-destructive/10 text-destructive">
              <TriangleAlert />
            </AlertDialogMedia>
            <AlertDialogTitle>离开当前报表？</AlertDialogTitle>
            <AlertDialogDescription>
              存在未保存的修改，离开后这些修改会丢失。确定要离开当前页面吗？
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel onClick={() => blocker.reset?.()}>继续编辑</AlertDialogCancel>
            <AlertDialogAction onClick={() => blocker.proceed?.()}>放弃修改</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}

/** Placeholder shown while the token is exchanged and while the designer boots. */
function FrameSkeleton({ className }: { className?: string }) {
  return (
    <div className={cn('flex flex-col gap-3 bg-muted/40 p-4', className)} aria-busy="true">
      <Skeleton className="h-9 w-64" />
      <div className="grid min-h-0 flex-1 grid-cols-3 gap-3">
        <Skeleton className="min-h-40 rounded-xl" />
        <Skeleton className="min-h-40 rounded-xl" />
        <Skeleton className="min-h-40 rounded-xl" />
      </div>
    </div>
  )
}
