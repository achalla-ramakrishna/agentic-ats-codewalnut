import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { useState } from 'react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { PlanBuilder } from './PlanBuilder'
import { Checklist, StepTabs } from './Steps'

function Tabs() {
  const [active, setActive] = useState('Paperwork')
  return (
    <StepTabs
      label="Onboarding steps"
      steps={[
        { step: 'Paperwork', done: 2, total: 2 },
        { step: 'Agentic engineering', done: 0, total: 1 },
        { step: 'Tech stack', done: 0, total: 3 },
      ]}
      active={active}
      onChange={setActive}
    >
      <p>Panel for {active}</p>
    </StepTabs>
  )
}

describe('StepTabs (ONB-26)', () => {
  it('shows one step at a time, with progress, Next, Previous and arrow keys', () => {
    render(<Tabs />)
    const tabs = within(screen.getByRole('tablist', { name: 'Onboarding steps' })).getAllByRole('tab')
    expect(tabs.map((t) => t.textContent)).toEqual(['✓Paperwork2/2', '2Agentic engineering0/1', '3Tech stack0/3'])
    expect(tabs[0]).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Panel for Paperwork')
    expect(screen.getByText('Step 1 of 3')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Next: Agentic engineering →' }))
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Panel for Agentic engineering')
    fireEvent.keyDown(screen.getByRole('tab', { name: /Agentic engineering/ }), { key: 'ArrowRight' })
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Panel for Tech stack')
    expect(screen.queryByRole('button', { name: /^Next/ })).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '← Agentic engineering' }))
    fireEvent.click(screen.getByRole('tab', { name: /Paperwork/ }))
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Panel for Paperwork')
  })
})

describe('Checklist (ONB-27)', () => {
  it('shows progress and ticks an item', () => {
    const onToggle = vi.fn()
    render(
      <Checklist
        label="Checklist for Laptop"
        items={[
          { id: 'a', title: 'Image the laptop', done: true, doneBy: 'Dev IT Owner' },
          { id: 'b', title: 'Record the asset tag', done: false },
        ]}
        onToggle={onToggle}
      />,
    )
    expect(screen.getByText('1 of 2 done')).toBeInTheDocument()
    expect(screen.getByText('Dev IT Owner')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('checkbox', { name: 'Record the asset tag' }))
    expect(onToggle).toHaveBeenCalledWith(expect.objectContaining({ id: 'b' }), true)
  })
})

describe('PlanBuilder (ONB-28)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('builds a plan from the client and stack, and adds only the tasks kept', async () => {
    const fetch = fakeFetch([
      {
        method: 'POST',
        path: '/onboarding/plan',
        body: {
          ai: true,
          usedKnowledge: ['Tasks from 2 earlier Sabre packets'],
          tasks: [
            {
              step: 'Tech stack', title: 'Front end: React', description: 'Ramp up on React', typeId: 't1',
              typeName: 'Training', newHire: true, dueOffsetDays: -4, doneMeans: null,
              subtasks: ['React components, props and hooks'],
            },
            {
              step: 'Day 1', title: 'Day 1 at Sabre: where to go', description: null, typeId: 't2',
              typeName: 'Team', newHire: true, dueOffsetDays: 0, doneMeans: null,
              subtasks: ['Collect the Sabre laptop', 'Collect your Sabre ID card'],
            },
          ],
        },
      },
    ])
    const onAdd = vi.fn()
    render(<PlanBuilder clientName="Sabre" role="Java Developer" onAdd={onAdd} onClose={() => {}} />)
    fireEvent.change(screen.getByRole('textbox', { name: 'Tech stack' }), { target: { value: 'React, Spring Boot, MongoDB' } })
    fireEvent.click(screen.getByRole('checkbox', { name: 'Domain' }))
    fireEvent.click(screen.getByRole('button', { name: 'Build plan' }))

    expect(await screen.findByText('Front end: React')).toBeInTheDocument()
    expect(screen.getByText(/Drafted by AI · please check/)).toHaveTextContent('Used: Tasks from 2 earlier Sabre packets.')
    expect(screen.getByRole('heading', { name: 'Day 1' })).toBeInTheDocument()
    expect(screen.getByText('Collect your Sabre ID card')).toBeInTheDocument()
    const sent = JSON.parse(fetch.mock.calls[0][1]?.body as string)
    expect(sent).toMatchObject({ clientName: 'Sabre', role: 'Java Developer', techStack: 'React, Spring Boot, MongoDB' })
    expect(sent.focus).not.toContain('DOMAIN')

    fireEvent.click(screen.getByRole('checkbox', { name: 'Keep Day 1 at Sabre: where to go' }))
    fireEvent.click(screen.getByRole('button', { name: 'Add 1 task' }))
    await waitFor(() => expect(onAdd).toHaveBeenCalled())
    expect(onAdd.mock.calls[0][0].map((t: { title: string }) => t.title)).toEqual(['Front end: React'])
  })
})
