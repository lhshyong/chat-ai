import { SseParser } from './sse';
import type {
  AssistantEvent,
  AssistantSettings,
  ChatMessage,
  SettingsUpdate,
  ToolDecision,
  ToolInfo,
} from './types';

export interface AssistantClientOptions {
  /** Base URL of the assistant endpoints, `/assistant` by default. */
  baseUrl?: string;
  /** Extra headers for every request, such as a CSRF token. */
  headers?: Record<string, string> | (() => Record<string, string>);
  /** Fetch credentials mode; `same-origin` by default. */
  credentials?: RequestCredentials;
}

/** Talks to the Spring Boot starter's endpoints. */
export class AssistantClient {
  readonly baseUrl: string;
  private readonly options: AssistantClientOptions;

  constructor(options: AssistantClientOptions = {}) {
    this.options = options;
    this.baseUrl = (options.baseUrl ?? '/assistant').replace(/\/+$/, '');
  }

  chat(conversationId: string, message: string, onEvent: (e: AssistantEvent) => void, signal?: AbortSignal) {
    return this.stream('/chat', { conversationId, message }, onEvent, signal);
  }

  confirm(
    conversationId: string,
    pendingId: string,
    decisions: ToolDecision[],
    onEvent: (e: AssistantEvent) => void,
    signal?: AbortSignal,
  ) {
    return this.stream('/confirm', { conversationId, pendingId, decisions }, onEvent, signal);
  }

  history(conversationId: string): Promise<ChatMessage[]> {
    return this.json(`/history?conversationId=${encodeURIComponent(conversationId)}`);
  }

  async clear(conversationId: string): Promise<void> {
    await this.request(`/history?conversationId=${encodeURIComponent(conversationId)}`, { method: 'DELETE' });
  }

  tools(): Promise<ToolInfo[]> {
    return this.json('/tools');
  }

  settings(): Promise<AssistantSettings> {
    return this.json('/settings');
  }

  saveSettings(update: SettingsUpdate): Promise<AssistantSettings> {
    return this.json('/settings', { method: 'PUT', body: JSON.stringify(update) });
  }

  private async stream(
    path: string,
    body: unknown,
    onEvent: (e: AssistantEvent) => void,
    signal?: AbortSignal,
  ): Promise<void> {
    const response = await this.request(path, {
      method: 'POST',
      body: JSON.stringify(body),
      headers: { Accept: 'text/event-stream' },
      signal,
    });
    if (!response.body) throw new Error('The server sent no stream');
    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    const parser = new SseParser();
    const emit = (messages: ReturnType<SseParser['push']>) => {
      for (const m of messages) {
        try {
          onEvent({ ...JSON.parse(m.data), type: m.event } as AssistantEvent);
        } catch {
          // ignore a malformed event rather than break the whole reply
        }
      }
    };
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      emit(parser.push(value));
    }
    emit(parser.flush());
  }

  private async json<T>(path: string, init: RequestInit = {}): Promise<T> {
    const response = await this.request(path, init);
    return (await response.json()) as T;
  }

  private async request(path: string, init: RequestInit): Promise<Response> {
    const extra = typeof this.options.headers === 'function' ? this.options.headers() : this.options.headers;
    const response = await fetch(this.baseUrl + path, {
      credentials: this.options.credentials ?? 'same-origin',
      ...init,
      headers: { 'Content-Type': 'application/json', ...extra, ...(init.headers as Record<string, string>) },
    });
    if (!response.ok) {
      const text = await response.text().catch(() => '');
      throw new Error(text || `Request failed with status ${response.status}`);
    }
    return response;
  }
}

/** A conversation id kept in local storage, so a page reload continues the same chat. */
export function storedConversationId(storageKey = 'picosoft-assistant:conversation', reset = false): string {
  const fresh = () => crypto.randomUUID();
  try {
    let id = reset ? null : localStorage.getItem(storageKey);
    if (!id) {
      id = fresh();
      localStorage.setItem(storageKey, id);
    }
    return id;
  } catch {
    return fresh();
  }
}
