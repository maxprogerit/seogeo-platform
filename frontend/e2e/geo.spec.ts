import { expect, test } from '@playwright/test'
import { card, openSite } from './helpers'

test('eight weeks of AI visibility history are shown with the latest numbers', async ({ page }) => {
  await openSite(page, 'AI visibility')
  await expect(page.getByText('Mentioned in answers')).toBeVisible()
  await expect(card(page, 'Trend').locator('svg').first()).toBeVisible()
  await expect(card(page, 'Who gets named')).toContainText('AquaPro Amsterdam')
  expect(await card(page, 'Run history').getByRole('row').count()).toBeGreaterThanOrEqual(9) // header + 8 runs
})

test('a manual check runs to completion and its answers can be read', async ({ page }) => {
  await openSite(page, 'AI visibility')
  const history = card(page, 'Run history')
  await expect(history.getByRole('row').nth(8)).toBeVisible() // header + the seeded runs
  const before = await history.getByRole('row').count()

  await page.getByRole('button', { name: 'Run check now' }).click()
  await expect(history.getByRole('row')).toHaveCount(before + 1)
  const newest = history.getByRole('row').nth(1)
  await expect(newest).toContainText('Manual')
  await expect(newest).toContainText('Completed', { timeout: 45_000 })
  await expect(page.getByRole('button', { name: 'Run check now' })).toBeEnabled()

  await newest.click()
  await expect(page).toHaveURL(/\/visibility\/runs\//)
  // One card per question, each with the assistant's answers.
  await expect(page.locator('section.card').first()).toContainText(/Named in \d+ of \d+ answers/)
})

test('a competitor can be added and removed', async ({ page }) => {
  await openSite(page, 'AI visibility')
  const brands = card(page, 'Tracked brands')
  const name = `Test Rival ${Date.now() % 100000}`
  await brands.getByLabel('Competitor name').fill(name)
  await brands.getByRole('button', { name: 'Add' }).click()
  await expect(brands).toContainText(name)
  await brands.getByRole('button', { name: `Remove ${name}` }).click()
  await expect(brands).not.toContainText(name)
})
