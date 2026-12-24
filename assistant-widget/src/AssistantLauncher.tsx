import { useState } from 'react';
import { AssistantChat, type AssistantChatProps } from './AssistantChat';

export interface AssistantLauncherProps extends AssistantChatProps {
  /** Label of the floating button. */
  buttonLabel?: string;
  /** Open on first render. */
  defaultOpen?: boolean;
}

/** A floating button in the corner that opens the chat in a panel. */
export function AssistantLauncher({ buttonLabel, defaultOpen, ...chat }: AssistantLauncherProps) {
  const [open, setOpen] = useState(defaultOpen ?? false);
  return (
    <div className="pa-launcher">
      {open && <AssistantChat {...chat} className="pa-panel" onClose={() => setOpen(false)} />}
      {!open && (
        <button type="button" className="pa-fab" onClick={() => setOpen(true)} aria-label={buttonLabel ?? 'Open assistant'}>
          {buttonLabel ?? 'Ask AI'}
        </button>
      )}
    </div>
  );
}
