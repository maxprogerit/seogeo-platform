import { expect, test } from '@playwright/test'
import { card, openSite } from './helpers'

test('a requested page is written, checked and can be approved', async ({ page }) => {
  await openSite(page, 'Content')
  const keyword = `drain unblocking amsterdam ${Date.now() % 100000}`
  await page.getByRole('button', { name: 'New page' }).first().click()
  await page.getByLabel('Target keyword').fill(keyword)
  await page.getByLabel(/^Brief/).fill('Mention that we unblock drains the same day.')
  await page.getByRole('button', { name: 'Write page' }).click()

  // Detail page: generation runs in the background, then the checks and the AI editor's review appear.
  await expect(page.getByRole('heading', { level: 2, name: keyword })).toBeVisible()
  await expect(page.getByText('Needs review', { exact: true })).toBeVisible({ timeout: 45_000 })
  await expect(card(page, /^Quality \d+\/100$/)).toBeVisible()
  await expect(card(page, 'AI editor')).toBeVisible()
  await expect(card(page, 'Search result preview')).toContainText(/drain unblocking/i)
  await expect(page.frameLocator('iframe[title="Page preview"]').locator('h1')).toBeVisible()

  await page.getByRole('button', { name: 'Approve' }).click()
  await expect(page.getByText('Approved', { exact: true })).toBeVisible()

  await page.getByRole('link', { name: '← All content' }).click()
  await expect(page.getByRole('row').filter({ hasText: keyword })).toContainText('Approved')
})
