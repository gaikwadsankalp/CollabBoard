import { test, expect, type Page } from '@playwright/test'
import { randomUUID } from 'node:crypto'

test('owner invites a new account and both users see the membership after acceptance', async ({ browser, page, baseURL }) => {
  const suffix = randomUUID()
  const team = 'Team ' + suffix
  const recipient = 'member-' + suffix + '@example.test'
  const guestContext = await browser.newContext({ baseURL })
  async function register(tab: Page, name: string, email: string) {
    await tab.getByLabel('Name', { exact: true }).fill(name)
    await tab.getByLabel('Email address').fill(email)
    await tab.getByLabel('Password', { exact: true }).fill('Fixture-' + suffix)
    await tab.getByRole('button', { name: 'Create an account' }).click()
  }
  try {
    await page.goto('/register')
    await register(page, 'Team owner', 'owner-' + suffix + '@example.test')
    await page.getByLabel('New organization').fill(team)
    await page.getByRole('button', { name: 'Create organization' }).click()
    await page.getByRole('link', { name: 'Settings' }).click()
    await page.getByLabel('Email address').fill(recipient)
    await page.getByRole('button', { name: 'Create invitation' }).click()
    const link = await page.getByLabel('One-time invitation link').inputValue()

    const guest = await guestContext.newPage()
    await guest.goto(link)
    await guest.getByRole('link', { name: 'Create an account' }).click()
    await register(guest, 'Invited member', recipient)
    await guest.getByRole('button', { name: 'Join organization' }).click()
    await expect(guest.getByRole('heading', { name: team, exact: true })).toBeVisible()
    await guest.getByRole('link', { name: 'Settings' }).click()
    await expect(guest.getByRole('button', { name: 'Leave' })).toBeVisible()
    await expect(guest.getByRole('button', { name: 'Create invitation' })).toHaveCount(0)
    await page.reload()
    await expect(page.getByRole('cell', { name: recipient })).toBeVisible()
    await expect(page.getByText('No pending invitations.')).toBeVisible()
  } finally { await guestContext.close() }
})
