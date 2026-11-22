import { test, expect, type Page } from '@playwright/test'
import { randomUUID } from 'node:crypto'

test('project and task lifecycle persist through the UI and a foreign account cannot view the project', async ({ page, browser, baseURL }) => {
  const suffix = randomUUID()
  const org = 'Studio ' + suffix
  async function register(tab: Page, prefix: string) {
    await tab.goto('/register')
    await tab.getByLabel('Name', { exact: true }).fill(prefix)
    await tab.getByLabel('Email address').fill(prefix + '-' + suffix + '@example.test')
    await tab.getByLabel('Password').fill('Fixture-' + suffix)
    await tab.getByRole('button', { name: 'Create an account' }).click()
    await expect(tab.getByLabel('New organization')).toBeVisible()
  }
  await register(page, 'owner')
  await page.getByLabel('New organization').fill(org)
  await page.getByRole('button', { name: 'Create organization' }).click()
  await page.getByRole('button', { name: 'Create project' }).click()
  await page.getByLabel('Project name').fill('Research')
  await page.getByLabel('Description').fill('Field notes')
  await page.getByRole('button', { name: 'Save project' }).click()
  await expect(page.getByRole('heading', { name: 'Research', exact: true })).toBeVisible()
  const projectUrl = page.url()
  await page.getByRole('button', { name: 'Edit project' }).click()
  await page.getByLabel('Project name').fill('Design research')
  await page.getByRole('button', { name: 'Save project' }).click()
  await expect(page.getByRole('heading', { name: 'Design research' })).toBeVisible()

  await page.getByRole('button', { name: 'Add task' }).first().click()
  await page.getByLabel('Title', { exact: true }).fill('Draft interview')
  await page.getByRole('button', { name: 'Save task' }).click()
  await page.getByRole('button', { name: 'Edit task' }).click()
  await page.getByRole('dialog', { name: 'Edit task' })
    .getByRole('combobox', { name: 'Status', exact: true }).selectOption('DONE')
  await page.getByRole('button', { name: 'Save task' }).click()
  await expect(page.getByRole('heading', { name: 'Done (1)' })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('heading', { name: 'Done (1)' })).toBeVisible()
  await page.getByRole('button', { name: 'Search and filter tasks' }).click()
  await page.getByLabel('Search title').fill('not present')
  await expect(page.getByText('No matching tasks.')).toBeVisible()

  const foreign = await browser.newContext({ baseURL })
  try {
    const outsider = await foreign.newPage()
    await register(outsider, 'outsider')
    await outsider.goto(projectUrl)
    await expect(outsider.getByRole('alert')).toContainText('not found')
    await expect(outsider.getByText('Design research')).toHaveCount(0)
  } finally { await foreign.close() }

  page.once('dialog', dialog => dialog.accept())
  await page.getByRole('button', { name: 'Delete project' }).click()
  await expect(page.getByText('Project deleted.')).toBeVisible()
  await expect(page.getByText('No projects on this page.')).toBeVisible()
})
