import { useLayoutEffect } from 'react'

import { createRootRoute, Outlet } from '@tanstack/react-router'

import { Toaster } from '@/components/ui/toast'
import { TooltipProvider } from '@/components/ui/tooltip'
import { useDarkTheme } from '@/layouts/route-chrome'
import { applyRouteTheme } from '@/lib/preferences/theme-utils'
import { AuthStoreProvider } from '@/stores/auth/auth-provider'
import { PreferencesStoreProvider } from '@/stores/preferences/preferences-provider'

import { NotFound } from './-components/not-found'
import { RootError } from './-components/root-error'

export const Route = createRootRoute({
  component: RootComponent,
  errorComponent: RootError,
  notFoundComponent: NotFound
})

function RootComponent() {
  return (
    <TooltipProvider>
      <AuthStoreProvider>
        <PreferencesStoreProvider>
          <RouteThemeSync />
          <Outlet />
          <Toaster />
        </PreferencesStoreProvider>
      </AuthStoreProvider>
    </TooltipProvider>
  )
}

/** A route-level palette belongs on `<html>`, otherwise portalled layers keep the user's theme. */
function RouteThemeSync() {
  const dark = useDarkTheme()

  useLayoutEffect(() => {
    applyRouteTheme(dark ? 'dark' : null)
    return () => applyRouteTheme(null)
  }, [dark])

  return null
}
