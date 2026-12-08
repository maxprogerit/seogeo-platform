import { expect, test } from '@playwright/test'
import { DEMO, SITE_NAME, SITE_URL, card, openDemo } from './helpers'

test('signed-out visitors are sent to the login page', async ({ page }) => {
  await page.goto('/usage')
  await expect(page).toHaveURL(/\/login$/)
  await expect(page.getByRole('heading', { name: 'Log in' })).toBeVisible()
})

test('a wrong password shows an error and keeps the visitor out', async ({ page }) => {
  await page.goto('/login')
  await page.getByLabel('Email').fill(DEMO.email)
  await page.getByLabel('Password').fill('not-the-password')
  await page.getByRole('button', { name: 'Log in', exact: true }).click()
  await expect(page.getByRole('alert')).toBeVisible()
  await expect(page).toHaveURL(/\/login$/)
})

test('the demo button opens the seeded workspace, and log out ends the session', async ({ page }) => {
  await openDemo(page)
  const row = page.getByRole('row').filter({ hasText: SITE_NAME })
  await expect(row).toBeVisible()
  await expect(row).toContainText('pages') // last crawl: "N pages"

  await page.getByRole('button', { name: 'Log out' }).click()
  await expect(page).toHaveURL(/\/login$/)
  await page.goto('/')
  await expect(page).toHaveURL(/\/login$/)
})

test('a new workspace adds a site and gets a crawl and an audit', async ({ page }) => {
  const email = `e2e-${Date.now()}@example.com`
  await page.goto('/login')
  await page.getByRole('link', { name: 'Create a workspace' }).click()
  await page.getByLabel('Company').fill('E2E Plumbing')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill('e2e-password-123')
  await page.getByRole('button', { name: 'Create workspace' }).click()

  await expect(page.getByRole('heading', { name: 'No sites yet' })).toBeVisible()
  await page.getByLabel('Website address').fill(SITE_URL)
  await page.getByRole('button', { name: 'Add site and crawl' }).click()

  // The site page opens while the crawl runs; the audit appears when it is done.
  await expect(page.getByRole('navigation', { name: 'Site sections' })).toBeVisible()
  await page.getByRole('navigation', { name: 'Site sections' }).getByRole('link', { name: 'Audit' }).click()
  await expect(card(page, /^Issues \(\d+\)$/)).toBeVisible({ timeout: 45_000 })
})
