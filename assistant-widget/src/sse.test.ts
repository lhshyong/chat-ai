import { describe, expect, it } from 'vitest';
import { SseParser } from './sse';

describe('SseParser', () => {
  it('parses events split across chunks', () => {
    const p = new SseParser();
    expect(p.push('event:text\ndata:{"te')).toEqual([]);
    expect(p.push('xt":"Hi"}\n\nevent:done\n')).toEqual([{ event: 'text', data: '{"text":"Hi"}' }]);
    expect(p.push('data:{}\n\n')).toEqual([{ event: 'done', data: '{}' }]);
  });

  it('handles CRLF, comments, spaces and multi-line data', () => {
    const p = new SseParser();
    expect(p.push(': ping\r\nevent: text\r\ndata: a\r\ndata: b\r\n\r\n')).toEqual([{ event: 'text', data: 'a\nb' }]);
  });

  it('flushes a last event without a blank line', () => {
    const p = new SseParser();
    p.push('event:error\ndata:{"message":"x"}');
    expect(p.flush()).toEqual([{ event: 'error', data: '{"message":"x"}' }]);
  });
});
