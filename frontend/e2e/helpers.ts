import { expect, type Page } from '@playwright/test'

export const DEMO = { email: 'demo@seogeo.dev', password: 'demo-password' }
export const SITE_NAME = 'Northside Plumbing'
/** Address of the bundled demo site as the backend sees it (a container name in Docker). */
export const SITE_URL = process.env.E2E_SITE_URL ?? 'http://northside-plumbing.example'

export async function openDemo(page: Page) {
  await page.goto('/login')
  await page.getByRole('button', { name: 'Open the demo workspace' }).click()
  await expect(page.getByRole('heading', { name: 'Sites' })).toBeVisible()
}

export async function openSite(page: Page, tab?: string) {
  await openDemo(page)
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: SITE_NAME }).click()
  await expect(page.getByRole('heading', { level: 1, name: SITE_NAME })).toBeVisible()
  if (tab) await page.getByRole('navigation', { name: 'Site sections' }).getByRole('link', { name: tab }).click()
}

/** A section card, found by its heading. */
export function card(page: Page, title: string | RegExp) {
  return page.locator('section.card').filter({ has: page.getByRole('heading', { level: 2, name: title }) })
}
