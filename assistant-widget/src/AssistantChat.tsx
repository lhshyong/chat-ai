import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { AssistantClient, storedConversationId, type AssistantClientOptions } from './client';
import type { AssistantEvent, AssistantSettings, ToolCall } from './types';

export interface AssistantChatProps extends AssistantClientOptions {
  /** Title in the header. */
  title?: string;
  /** First line shown in an empty chat. */
  greeting?: string;
  /** Local storage key of the conversation id. */
  storageKey?: string;
  /** Shows a close button that calls this. */
  onClose?: () => void;
  className?: string;
}

type Line =
  | { kind: 'user'; text: string }
  | { kind: 'assistant'; text: string }
  | { kind: 'note'; text: string }
  | { kind: 'error'; text: string };

interface Pending {
  pendingId: string;
  calls: ToolCall[];
}

export function AssistantChat(props: AssistantChatProps) {
  const { baseUrl, headers, credentials } = props;
  const client = useMemo(() => new AssistantClient({ baseUrl, headers, credentials }), [baseUrl, headers, credentials]);
  const [conversationId, setConversationId] = useState(() => storedConversationId(props.storageKey));
  const [lines, setLines] = useState<Line[]>([]);
  const [pending, setPending] = useState<Pending | null>(null);
  const [busy, setBusy] = useState(false);
  const [input, setInput] = useState('');
  const [view, setView] = useState<'chat' | 'settings'>('chat');
  const [settings, setSettings] = useState<AssistantSettings | null>(null);
  const scroller = useRef<HTMLDivElement>(null);

  useEffect(() => {
    let cancelled = false;
    client
      .history(conversationId)
      .then((history) => {
        // keep anything typed while the history was loading
        if (!cancelled) setLines((prev) => (prev.length ? prev : history.map((m) => ({ kind: m.role, text: m.text }))));
      })
      .catch(() => undefined);
    client
      .settings()
      .then((s) => {
        if (!cancelled) setSettings(s);
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [client, conversationId]);

  useEffect(() => {
    const el = scroller.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [lines, pending]);

  const handle = useCallback((event: AssistantEvent) => {
    switch (event.type) {
      case 'text':
        setLines((prev) => {
          const last = prev[prev.length - 1];
          if (last?.kind === 'assistant') {
            return [...prev.slice(0, -1), { kind: 'assistant', text: last.text + event.text }];
          }
          return [...prev, { kind: 'assistant', text: event.text }];
        });
        break;
      case 'confirmation':
        setPending({ pendingId: event.pendingId, calls: event.calls });
        break;
      case 'tool':
        setLines((prev) => [
          ...prev,
          { kind: 'note', text: `${event.allowed ? 'Approved' : 'Declined'}: ${event.name}` },
        ]);
        break;
      case 'error':
        setLines((prev) => [...prev, { kind: 'error', text: event.message }]);
        break;
      case 'done':
        break;
    }
  }, []);

  const run = useCallback(
    async (call: () => Promise<void>) => {
      setBusy(true);
      try {
        await call();
      } catch (e) {
        setLines((prev) => [...prev, { kind: 'error', text: e instanceof Error ? e.message : String(e) }]);
      } finally {
        setBusy(false);
      }
    },
    [],
  );

  const send = useCallback(() => {
    const text = input.trim();
    if (!text || busy || pending) return;
    setInput('');
    setLines((prev) => [...prev, { kind: 'user', text }]);
    void run(() => client.chat(conversationId, text, handle));
  }, [input, busy, pending, run, client, conversationId, handle]);

  const decide = useCallback(
    (decisions: Record<string, boolean>, note?: string) => {
      if (!pending) return;
      const current = pending;
      setPending(null);
      void run(() =>
        client.confirm(
          conversationId,
          current.pendingId,
          current.calls.map((c) => ({ key: c.key, allow: decisions[c.key] ?? false, message: note })),
          handle,
        ),
      );
    },
    [pending, run, client, conversationId, handle],
  );

  const newChat = useCallback(async () => {
    await client.clear(conversationId).catch(() => undefined);
    setLines([]);
    setPending(null);
    setConversationId(storedConversationId(props.storageKey, true));
  }, [client, conversationId, props.storageKey]);

  const needsKey = settings !== null && !settings.hasApiKey;

  return (
    <div className={`pa-chat ${props.className ?? ''}`}>
      <header className="pa-header">
        <span className="pa-title">{props.title ?? 'Assistant'}</span>
        <div className="pa-header-actions">
          {view === 'chat' && (
            <button type="button" className="pa-link" onClick={newChat} disabled={busy}>
              New chat
            </button>
          )}
          <button type="button" className="pa-link" onClick={() => setView(view === 'chat' ? 'settings' : 'chat')}>
            {view === 'chat' ? 'Settings' : 'Back'}
          </button>
          {props.onClose && (
            <button type="button" className="pa-link" aria-label="Close" onClick={props.onClose}>
              ✕
            </button>
          )}
        </div>
      </header>

      {view === 'settings' ? (
        <SettingsPanel
          client={client}
          settings={settings}
          onSaved={(s) => {
            setSettings(s);
            setView('chat');
          }}
        />
      ) : (
        <>
          <div className="pa-messages" ref={scroller}>
            {needsKey && (
              <div className="pa-banner">
                Add your API key to start.{' '}
                <button type="button" className="pa-link" onClick={() => setView('settings')}>
                  Open settings
                </button>
              </div>
            )}
            {lines.length === 0 && !needsKey && (
              <div className="pa-empty">{props.greeting ?? 'Ask me anything about this app.'}</div>
            )}
            {lines.map((line, i) => (
              <div key={i} className={`pa-line pa-${line.kind}`}>
                {line.text}
              </div>
            ))}
            {busy && <div className="pa-typing" aria-label="Assistant is typing">…</div>}
            {pending && <ConfirmationCard pending={pending} onDecide={decide} />}
          </div>
          <form
            className="pa-input"
            onSubmit={(e) => {
              e.preventDefault();
              send();
            }}
          >
            <textarea
              value={input}
              placeholder={pending ? 'Approve or decline the action above first' : 'Type a message'}
              rows={1}
              disabled={!!pending}
              onChange={(e) => setInput(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault();
                  send();
                }
              }}
            />
            <button type="submit" className="pa-send" disabled={busy || !!pending || !input.trim()}>
              Send
            </button>
          </form>
        </>
      )}
    </div>
  );
}

function ConfirmationCard({
  pending,
  onDecide,
}: {
  pending: Pending;
  onDecide: (decisions: Record<string, boolean>, note?: string) => void;
}) {
  const [choice, setChoice] = useState<Record<string, boolean>>(() =>
    Object.fromEntries(pending.calls.map((c) => [c.key, true])),
  );
  const [note, setNote] = useState('');
  const many = pending.calls.length > 1;
  const all = (allow: boolean) => Object.fromEntries(pending.calls.map((c) => [c.key, allow]));

  return (
    <div className="pa-confirm" role="group" aria-label="Approve action">
      <div className="pa-confirm-title">The assistant wants to run {many ? 'these actions' : 'this action'}:</div>
      {pending.calls.map((call) => (
        <div key={call.key} className="pa-call">
          {many && (
            <input
              type="checkbox"
              aria-label={`Allow ${call.name}`}
              checked={choice[call.key] ?? false}
              onChange={(e) => setChoice({ ...choice, [call.key]: e.target.checked })}
            />
          )}
          <div>
            <div className="pa-call-name">{call.name}</div>
            <pre className="pa-call-args">{prettyJson(call.arguments)}</pre>
          </div>
        </div>
      ))}
      <input
        className="pa-note"
        placeholder="Optional note if you decline"
        value={note}
        onChange={(e) => setNote(e.target.value)}
      />
      <div className="pa-confirm-actions">
        <button type="button" className="pa-approve" onClick={() => onDecide(many ? choice : all(true))}>
          {many ? 'Run selected' : 'Approve'}
        </button>
        <button type="button" className="pa-decline" onClick={() => onDecide(all(false), note || undefined)}>
          Decline {many ? 'all' : ''}
        </button>
      </div>
    </div>
  );
}

function SettingsPanel({
  client,
  settings,
  onSaved,
}: {
  client: AssistantClient;
  settings: AssistantSettings | null;
  onSaved: (s: AssistantSettings) => void;
}) {
  const [apiKey, setApiKey] = useState('');
  const [model, setModel] = useState(settings?.model ?? '');
  const [baseUrl, setBaseUrl] = useState(settings?.baseUrl ?? '');
  const [systemPrompt, setSystemPrompt] = useState(settings?.systemPrompt ?? '');
  const [reasoningEffort, setReasoningEffort] = useState(settings?.reasoningEffort ?? '');
  const [api, setApi] = useState(settings?.api && settings.api !== 'auto' ? settings.api : '');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  if (!settings) return <div className="pa-settings">Loading settings…</div>;
  const editable = settings.editable;

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      onSaved(
        await client.saveSettings({
          provider: 'openai',
          model,
          baseUrl,
          systemPrompt,
          reasoningEffort,
          api: api || 'auto',
          ...(apiKey ? { apiKey } : {}),
        }),
      );
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setSaving(false);
    }
  };

  return (
    <form
      className="pa-settings"
      onSubmit={(e) => {
        e.preventDefault();
        void save();
      }}
    >
      <label>
        OpenAI API key
        <input
          type="password"
          autoComplete="off"
          value={apiKey}
          disabled={!editable}
          placeholder={settings.hasApiKey ? `Saved (${settings.apiKey}). Type to replace.` : 'sk-…'}
          onChange={(e) => setApiKey(e.target.value)}
        />
      </label>
      <label>
        Model
        <input value={model} disabled={!editable} placeholder="Provider default" onChange={(e) => setModel(e.target.value)} />
      </label>
      <label>
        Base URL (optional, for OpenAI-compatible servers)
        <input
          value={baseUrl}
          disabled={!editable}
          placeholder="https://api.openai.com/v1"
          onChange={(e) => setBaseUrl(e.target.value)}
        />
      </label>
      <label>
        Reasoning effort
        <select value={reasoningEffort} disabled={!editable} onChange={(e) => setReasoningEffort(e.target.value)}>
          <option value="">Model default</option>
          {['none', 'low', 'medium', 'high', 'xhigh', 'max'].map((v) => (
            <option key={v} value={v}>
              {v}
            </option>
          ))}
        </select>
      </label>
      <label>
        API
        <select value={api} disabled={!editable} onChange={(e) => setApi(e.target.value)}>
          <option value="">Automatic (Responses for OpenAI, Chat Completions for other servers)</option>
          <option value="responses">Responses</option>
          <option value="chat-completions">Chat Completions</option>
        </select>
      </label>
      <label>
        System prompt
        <textarea
          rows={4}
          value={systemPrompt}
          disabled={!editable}
          placeholder={settings.defaultSystemPrompt ?? ''}
          onChange={(e) => setSystemPrompt(e.target.value)}
        />
      </label>
      {error && <div className="pa-line pa-error">{error}</div>}
      {editable ? (
        <button type="submit" className="pa-send" disabled={saving}>
          {saving ? 'Saving…' : 'Save'}
        </button>
      ) : (
        <div className="pa-empty">Settings are managed by the administrator.</div>
      )}
    </form>
  );
}

function prettyJson(text: string): string {
  try {
    return JSON.stringify(JSON.parse(text), null, 2);
  } catch {
    return text;
  }
}
