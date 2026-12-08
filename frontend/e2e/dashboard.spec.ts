import { expect, test } from '@playwright/test'
import { card, openSite } from './helpers'

test('overview shows the visibility trend, top issues and the review queue', async ({ page }) => {
  await openSite(page)
  const trend = card(page, 'AI visibility over time')
  await expect(trend.locator('svg').first()).toBeVisible()
  await expect(card(page, 'Top issues').getByRole('listitem').or(card(page, 'Top issues').getByRole('row')).first()).toBeVisible()
  await expect(card(page, 'Review queue')).toContainText('amsterdam')
})

test('audit lists issues, filters them by category and explains the fix', async ({ page }) => {
  await openSite(page, 'Audit')
  const issues = card(page, /^Issues \(\d+\)$/)
  const rows = issues.locator('tbody tr')
  await expect(rows.first()).toBeVisible()
  const all = await rows.count()

  // The demo site blocks GPTBot in robots.txt, so there is at least one AI-readiness issue.
  await page.getByRole('group', { name: 'Filter by category' }).getByRole('button', { name: 'AI readiness' }).click()
  await expect(rows.first()).toBeVisible()
  const ai = await rows.count()
  expect(ai).toBeLessThan(all)
  for (let i = 0; i < ai; i++) await expect(rows.nth(i).locator('td').nth(1)).toHaveText('AI readiness')

  await rows.first().click()
  await expect(issues.getByText('How to fix:')).toBeVisible()
  await expect(card(page, /^Crawled pages \(\d+\)$/)).toContainText('/services/leak-repair')
})

test('brand profile shows what the AI read from the site', async ({ page }) => {
  await openSite(page, 'Brand profile')
  await expect(card(page, /^Services \(\d+\)$/)).toBeVisible()
  await expect(card(page, 'Contact')).toBeVisible()
  await expect(card(page, 'Tone of voice')).toBeVisible()
})

test('usage shows AI cost per day and per task', async ({ page }) => {
  await openSite(page)
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: /AI usage/ }).click()
  await expect(card(page, 'Cost per day').locator('svg').first()).toBeVisible()
  const byTask = card(page, 'By task and model')
  await expect(byTask).toContainText('AI visibility answers')
  await expect(byTask).toContainText('Writing pages')
})
