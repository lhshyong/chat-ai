import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { AssistantChat } from './AssistantChat';

function sse(events: Array<[string, unknown]>): Response {
  const body = events.map(([e, d]) => `event:${e}\ndata:${JSON.stringify(d)}\n\n`).join('');
  return new Response(body, { headers: { 'Content-Type': 'text/event-stream' } });
}

function json(value: unknown): Response {
  return new Response(JSON.stringify(value), { headers: { 'Content-Type': 'application/json' } });
}

const settings = { hasApiKey: true, editable: true, apiKey: '********1234' };

describe('AssistantChat', () => {
  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    localStorage.clear();
  });

  it('streams a reply and asks before running a risky tool', async () => {
    const calls: Array<{ url: string; body?: string }> = [];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init?: RequestInit) => {
        calls.push({ url, body: init?.body as string | undefined });
        if (url.startsWith('/assistant/history')) return json([]);
        if (url === '/assistant/settings') return json(settings);
        if (url === '/assistant/chat') {
          return sse([
            ['text', { text: 'Placing ' }],
            ['text', { text: 'the order.' }],
            ['confirmation', { pendingId: 'p1', calls: [{ key: 'c1', name: 'placeOrder', arguments: '{"qty":1}' }] }],
          ]);
        }
        if (url === '/assistant/confirm') {
          return sse([
            ['tool', { key: 'c1', name: 'placeOrder', allowed: true }],
            ['text', { text: 'Done.' }],
            ['done', { sessionId: 's' }],
          ]);
        }
        throw new Error('unexpected ' + url);
      }),
    );

    render(<AssistantChat />);
    fireEvent.change(screen.getByPlaceholderText('Type a message'), { target: { value: 'buy 1' } });
    fireEvent.click(screen.getByText('Send'));

    await screen.findByText('Placing the order.');
    expect(await screen.findByText('placeOrder')).toBeTruthy();
    expect(screen.getByText(/"qty": 1/)).toBeTruthy();

    fireEvent.click(screen.getByText('Approve'));

    await screen.findByText('Done.');
    expect(screen.getByText('Approved: placeOrder')).toBeTruthy();
    const confirm = calls.find((c) => c.url === '/assistant/confirm');
    expect(JSON.parse(confirm!.body!)).toMatchObject({ pendingId: 'p1', decisions: [{ key: 'c1', allow: true }] });
  });

  it('prompts for an API key when none is set', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) =>
        url === '/assistant/settings' ? json({ hasApiKey: false, editable: true }) : json([]),
      ),
    );

    render(<AssistantChat />);

    await waitFor(() => expect(screen.getByText(/Add your API key/)).toBeTruthy());
    fireEvent.click(screen.getByText('Open settings'));
    expect(screen.getByText('OpenAI API key')).toBeTruthy();
  });
});
