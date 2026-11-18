import { test, expect, type Page } from '@playwright/test'

const username = process.env.E2E_USERNAME || 'admin'
const password = process.env.E2E_PASSWORD || 'demo123'

async function login(page: Page) {
  await page.goto('/app/?lang=en', { waitUntil: 'networkidle' })
  const signIn = page.getByRole('button', { name: 'Sign in' })
  await expect(signIn).toBeVisible({ timeout: 30_000 })
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password').fill(password)
  await signIn.click()
  await expect(page.getByRole('heading', { name: 'Good morning, Mia' })).toBeVisible({ timeout: 30_000 })
  await page.evaluate(async (stepUpPassword) => {
    const response = await fetch('/api/v1/auth/step-up', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ password: stepUpPassword }),
    })
    if (!response.ok) throw new Error(`Step-up failed: ${response.status}`)
  }, password)
}

test.describe('O365 Admin smoke', () => {
  test('login and portfolio dashboard', async ({ page }) => {
    await login(page)
    await expect(page.getByText('Tenant health, license capacity, and recent activity across your Microsoft 365 portfolio.')).toBeVisible()
    await expect(page.getByText('Tenants', { exact: true }).first()).toBeVisible()
    await expect(page.locator('.kpi-grid')).toBeVisible()
  })

  test('switch tenant from the topbar keeps the current page', async ({ page }) => {
    await login(page)
    await page.goto('/app/t/1/users?status=Enabled&lang=en')
    await page.locator('.tenant-trigger').click()
    const options = page.locator('.tenant-option')
    await expect(options).toHaveCount(5)
    await options.nth(1).click()
    await expect(page).toHaveURL(/\/app\/t\/\d+\/users\?status=Enabled&lang=en/)
    await expect(page.getByText('Fabrikam · Identity')).toBeVisible()
    await expect(page.locator('.tenant-context-bar')).toHaveCount(0)
  })

  test('create, disable, and delete a user', async ({ page }) => {
    await login(page)
    await page.goto('/app/t/1/users?lang=en')
    const stamp = Date.now()
    const name = `E2E Smoke ${stamp}`
    const nickname = `e2e${stamp}`

    await page.getByRole('button', { name: 'Create user' }).click()
    const modal = page.locator('.modal')
    await modal.locator('input').nth(0).fill(name)
    await modal.locator('input').nth(1).fill(nickname)
    await modal.getByLabel('Initial password').fill('E2E-Test-Pass-123!')
    await modal.getByRole('button', { name: 'Create user' }).click()
    await expect(page.getByText(name)).toBeVisible({ timeout: 15_000 })

    await page.getByPlaceholder('Search name or UPN...').fill(nickname)
    const row = page.locator('table.data-table tbody tr').filter({ hasText: name })
    await expect(row).toHaveCount(1)
    await row.click()
    await page.locator('.drawer').getByRole('button', { name: 'Disable' }).click()
    await expect(page.locator('.drawer')).toContainText('Disabled', { timeout: 15_000 })

    await page.locator('.drawer').getByRole('button', { name: 'Delete', exact: true }).click()
    const deleteModal = page.locator('.modal')
    await expect(deleteModal).toContainText('Delete')
    await deleteModal.getByRole('button', { name: 'Delete users' }).click()
    await expect(page.getByText(name)).toHaveCount(0, { timeout: 20_000 })
  })

  test('resource pages load without route errors', async ({ page }) => {
    await login(page)
    for (const path of [
      '/app/t/1/users?lang=en',
      '/app/t/1/licenses?lang=en',
      '/app/t/1/domains?lang=en',
      '/app/t/1/apps?lang=en',
      '/app/t/1/invitations?lang=en',
      '/app/reports?lang=en',
      '/app/alerts?lang=en',
      '/app/operations?lang=en',
      '/app/settings?lang=en',
    ]) {
      await page.goto(path)
      await expect(page.locator('.page-title')).toBeVisible()
      await expect(page.getByText('Page not found')).toHaveCount(0)
    }
  })

  test('theme toggle persists the selected theme', async ({ page }) => {
    await login(page)
    const before = await page.locator('html').getAttribute('data-theme')
    await page.getByRole('button', { name: 'Toggle theme' }).click()
    await expect(page.locator('html')).not.toHaveAttribute('data-theme', before ?? 'light')
    await page.reload()
    await expect(page.locator('html')).toHaveAttribute('data-theme', before === 'dark' ? 'light' : 'dark')
  })
})
