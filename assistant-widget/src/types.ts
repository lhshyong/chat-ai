export interface ToolCall {
  key: string;
  name: string;
  arguments: string;
}

export type AssistantEvent =
  | { type: 'text'; text: string }
  | { type: 'confirmation'; pendingId: string; calls: ToolCall[] }
  | { type: 'tool'; key: string; name: string; allowed: boolean }
  | { type: 'done'; sessionId: string }
  | { type: 'error'; message: string };

export interface ChatMessage {
  role: 'user' | 'assistant';
  text: string;
}

export interface ToolDecision {
  key: string;
  allow: boolean;
  message?: string;
}

export interface AssistantSettings {
  provider?: string | null;
  model?: string | null;
  baseUrl?: string | null;
  apiKey?: string | null;
  hasApiKey: boolean;
  systemPrompt?: string | null;
  defaultSystemPrompt?: string | null;
  reasoningEffort?: string | null;
  api?: string | null;
  editable: boolean;
}

export interface SettingsUpdate {
  provider?: string;
  model?: string;
  baseUrl?: string;
  apiKey?: string;
  systemPrompt?: string;
  reasoningEffort?: string;
  api?: string;
}

export interface ToolInfo {
  name: string;
  description: string;
  requiresConfirmation: boolean;
}
