import React, { useEffect, useState } from 'react';
import { Trash2, X } from 'lucide-react';
import type { KomnibusPaletteSpec, NoteReply, PageNote } from '../core/models';
import { fetchRepliesForNote, upsertReply } from '../core/db';
import { ApplePencilCanvas } from './ApplePencilCanvas';

interface NoteThreadSheetProps {
  note: PageNote;
  palette: KomnibusPaletteSpec;
  authorId: string;
  authorName: string;
  onDelete: (noteId: string) => void;
  onClose: () => void;
}

export const NoteThreadSheet: React.FC<NoteThreadSheetProps> = ({
  note,
  palette,
  authorId,
  authorName,
  onDelete,
  onClose,
}) => {
  const [replies, setReplies] = useState<NoteReply[]>([]);
  const [draft, setDraft] = useState('');

  useEffect(() => {
    void fetchRepliesForNote(note.id).then(setReplies);
  }, [note.id]);

  const sendReply = async () => {
    const text = draft.trim();
    if (!text) return;
    const reply: NoteReply = {
      id: `rep_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      noteId: note.id,
      authorId,
      authorName,
      text,
      createdAtEpochMs: Date.now(),
    };
    await upsertReply(reply);
    setReplies((prev) => [...prev, reply]);
    setDraft('');
  };

  return (
    <div className="komnibus-modal-backdrop" onClick={onClose}>
      <div
        className="komnibus-modal"
        style={{ backgroundColor: palette.surface, color: palette.onBackground }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="komnibus-modal-header">
          <div>
            <div style={{ fontWeight: 900, fontSize: 15 }}>{note.authorName}'s Sticky Note</div>
            <div style={{ fontSize: 11, color: palette.onSurfaceVariant }}>Page {note.pageIndex + 1}</div>
          </div>
          <div style={{ display: 'flex', gap: 6 }}>
            <button
              type="button"
              className="komnibus-icon-btn"
              style={{ color: palette.primary }}
              onClick={() => {
                onDelete(note.id);
                onClose();
              }}
              aria-label="Delete note"
            >
              <Trash2 size={18} />
            </button>
            <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} onClick={onClose}>
              <X size={18} />
            </button>
          </div>
        </div>
        <div className="komnibus-modal-body">
          <div
            style={{
              backgroundColor: note.colorHex || '#FEF08A',
              color: '#101218',
              borderRadius: 12,
              padding: 12,
              border: '1.5px solid #101218',
            }}
          >
            {note.strokes && note.strokes.length > 0 && (
              <ApplePencilCanvas strokes={note.strokes} onChange={() => {}} readOnly height={120} />
            )}
            {note.text && <div style={{ fontSize: 14, fontWeight: 600, marginTop: note.strokes?.length ? 8 : 0 }}>{note.text}</div>}
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ fontSize: 11, fontWeight: 900, color: palette.onSurfaceVariant }}>
              REPLIES ({replies.length})
            </div>
            {replies.map((r) => (
              <div
                key={r.id}
                style={{
                  backgroundColor: palette.elevated,
                  borderRadius: 8,
                  padding: '8px 10px',
                  fontSize: 13,
                }}
              >
                <div style={{ fontWeight: 800, fontSize: 11, color: palette.secondary }}>{r.authorName}</div>
                <div>{r.text}</div>
              </div>
            ))}
          </div>

          <div style={{ display: 'flex', gap: 8 }}>
            <input
              className="komnibus-input"
              placeholder="Write a reply..."
              value={draft}
              onChange={(e) => setDraft(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && void sendReply()}
              style={{
                backgroundColor: palette.elevated,
                color: palette.onBackground,
                border: `1px solid ${palette.outline}`,
              }}
            />
            <button
              type="button"
              className="komnibus-primary-btn"
              style={{ marginTop: 0, backgroundColor: palette.primary, color: palette.onPrimary }}
              onClick={() => void sendReply()}
            >
              Send
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
