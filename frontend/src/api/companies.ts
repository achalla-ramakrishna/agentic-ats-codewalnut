import { api } from './client'
import type { CompanyOption, ProductModule } from './types'

/** Companies on the platform (ADR-0034). */
export type CompanyStatus = 'ACTIVE' | 'SUSPENDED'

export interface CompanyView {
  id: string
  name: string
  slug: string
  status: CompanyStatus
  modules: ProductModule[]
  domains: string[]
  activeMembers: number
  createdAt: string
}

export interface NewCompany {
  name: string
  slug: string
  modules: ProductModule[]
  domains: string[]
  adminEmail: string
  adminName?: string
}

export const switchCompany = (companyId: string) =>
  api<CompanyOption>('/me/company', { method: 'POST', body: JSON.stringify({ companyId }) })

export const listCompanies = () => api<CompanyView[]>('/platform/companies')

export const createCompany = (input: NewCompany) =>
  api<CompanyView>('/platform/companies', { method: 'POST', body: JSON.stringify(input) })

export const updateCompany = (
  id: string,
  patch: { name?: string; status?: CompanyStatus; modules?: ProductModule[]; domains?: string[] },
) => api<CompanyView>(`/platform/companies/${id}`, { method: 'PUT', body: JSON.stringify(patch) })

/** "acme-software" from "Acme Software". */
export function slugFor(name: string): string {
  return name
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 60)
}
