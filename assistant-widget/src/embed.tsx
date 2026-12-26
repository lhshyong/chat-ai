import { createRoot, type Root } from 'react-dom/client';
import { AssistantChat, type AssistantChatProps } from './AssistantChat';
import { AssistantLauncher, type AssistantLauncherProps } from './AssistantLauncher';
import './styles.css';

/**
 * Script-tag entry. Load it from the starter:
 *
 *   <script src="/assistant-ui/assistant-widget.js" data-base-url="/assistant" defer></script>
 *
 * With no other attributes it adds the floating launcher. Set data-mount="#id" to render the
 * full chat inside that element instead, or data-auto="false" to call
 * PicosoftAssistant.mount / PicosoftAssistant.launcher yourself.
 */
const script = document.currentScript as HTMLScriptElement | null;

function ensureStylesheet() {
  if (!script?.src || document.querySelector('link[data-picosoft-assistant]')) return;
  const link = document.createElement('link');
  link.rel = 'stylesheet';
  link.href = new URL('assistant-widget.css', script.src).toString();
  link.dataset.picosoftAssistant = '';
  document.head.appendChild(link);
}

export function mount(target: Element | string, options: AssistantChatProps = {}): Root {
  ensureStylesheet();
  const el = typeof target === 'string' ? document.querySelector(target) : target;
  if (!el) throw new Error(`Picosoft Assistant: no element ${String(target)}`);
  const root = createRoot(el);
  root.render(<AssistantChat {...options} />);
  return root;
}

export function launcher(options: AssistantLauncherProps = {}): Root {
  ensureStylesheet();
  const host = document.createElement('div');
  document.body.appendChild(host);
  const root = createRoot(host);
  root.render(<AssistantLauncher {...options} />);
  return root;
}

function autoInit() {
  const data = script?.dataset ?? {};
  if (data.auto === 'false') return;
  const options: AssistantLauncherProps = {
    baseUrl: data.baseUrl,
    title: data.title,
    greeting: data.greeting,
  };
  if (data.mount) mount(data.mount, options);
  else launcher(options);
}

if (document.readyState === 'loading') {
  document.addEventListener('DOMContentLoaded', autoInit);
} else {
  autoInit();
}
