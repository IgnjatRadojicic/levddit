import { isValidElement } from 'react'
import { matchRoutes } from 'react-router'
import { describe, expect, it } from 'vitest'
import { AdminDashboardPage } from '@/pages/admin/AdminDashboardPage'
import { AdminUsersPage } from '@/pages/admin/AdminUsersPage'
import { NotFoundPage } from '@/pages/not-found/NotFoundPage'
import { adminDocumentRoutes } from './admin-routes'

function matchedComponent(path: string) {
  const element = matchRoutes(adminDocumentRoutes, path)?.at(-1)?.route.element
  return isValidElement(element) ? element.type : undefined
}

describe('admin document routes', () => {
  it('opens the overview through the root or index document', () => {
    expect(matchedComponent('/admin-app/')).toBe(AdminDashboardPage)
    expect(matchedComponent('/admin-app/index.html')).toBe(AdminDashboardPage)
  })
  it('matches a refreshed deep link without redirecting to the public document', () => {
    expect(matchedComponent('/admin-app/users?status=banned')).toBe(AdminUsersPage)
    expect(matchedComponent('/admin-app/unknown')).toBe(NotFoundPage)
    expect(matchRoutes(adminDocumentRoutes, '/communities')?.at(-1)?.route.path).toBe('*')
  })
})
