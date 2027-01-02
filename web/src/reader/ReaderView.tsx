import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Bookmark,
  ChevronLeft,
  Eye,
  EyeOff,
  MapPin,
  Settings2,
  Sparkles,
  StickyNote,
  X,
} from 'lucide-react';
import type {
  Entry,
  InkStroke,
  KomnibusPaletteSpec,
  PageNote,
  PanelBox,
  ReaderColorFilter,
  ReadingMode,
  SmartPanelStop,
  StickyNoteVisibilityMode,
  Work,
} from '../core/models';
import { READING_MODE_LABELS, isReadingModeRtl, isReadingModeSmartPanel } from '../core/models';
import { deleteNote, fetchNotesForIssue, upsertEntry, upsertNote } from '../core/db';
import { usePreferences } from '../core/preferences';
import type { ComicPageSource } from './archivePageSource';
import { loadHtmlImage } from './archivePageSource';
import {
  FULL_PAGE_OVERVIEW,
  SmartPanelNavigationPlanner,
  computeStopTransform,
  detectPanelsFromImage,
} from './smartPanelEngine';
import { readerCssFilter, renderCrispInkCanvas } from './crispInkRenderer';
import { computeDHashFromImage, isNoteTrustedForPage } from '../notes/pageVisualHasher';
import { ApplePencilCanvas } from '../notes/ApplePencilCanvas';
import { NoteThreadSheet } from '../notes/NoteThreadSheet';

interface ReaderViewProps {
  work: Work;
  entry: Entry;
  source: ComicPageSource;
  palette: KomnibusPaletteSpec;
  onClose: () => void;
}

const STICKY_COLORS = ['#FEF08A', '#BBF7D0', '#BAE6FD', '#FBCFE8', '#FED7AA'];

export const ReaderView: React.FC<ReaderViewProps> = ({
  work,
  entry,
  source,
  palette,
  onClose,
}) => {
  const { prefs, updatePrefs, toggleBookmark } = usePreferences();

  const [currentPage, setCurrentPage] = useState(() =>
    Math.max(0, Math.min(entry.lastPageRead || 0, Math.max(0, source.pageCount - 1)))
  );
  const [pageUrl, setPageUrl] = useState<string | null>(null);
  const [secondPageUrl, setSecondPageUrl] = useState<string | null>(null);
  const [imgSize, setImgSize] = useState({ w: 0, h: 0 });
  const [readingMode, setReadingMode] = useState<ReadingMode>(prefs.defaultReadingMode);
  const [showHud, setShowHud] = useState(true);
  const [showSettings, setShowSettings] = useState(false);

  // Smart Panel state
  const [panels, setPanels] = useState<PanelBox[]>([]);
  const [panelStops, setPanelStops] = useState<SmartPanelStop[]>([FULL_PAGE_OVERVIEW]);
  const [stopIndex, setStopIndex] = useState(0);
  const [startAtLastStop, setStartAtLastStop] = useState(false);

  // Notes state
  const [allIssueNotes, setAllIssueNotes] = useState<PageNote[]>([]);
  const [pageHashes, setPageHashes] = useState<Record<number, string>>({});
  const [placingSticky, setPlacingSticky] = useState(false);
  const [inlineDraft, setInlineDraft] = useState<{ x: number; y: number } | null>(null);
  const [draftText, setDraftText] = useState('');
  const [draftStrokes, setDraftStrokes] = useState<InkStroke[]>([]);
  const [draftColor, setDraftColor] = useState(STICKY_COLORS[0]);
  const [selectedNote, setSelectedNote] = useState<PageNote | null>(null);

  const stageRef = useRef<HTMLDivElement | null>(null);
  const crispCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const longPressTimerRef = useRef<number | null>(null);
  const [viewport, setViewport] = useState({ w: window.innerWidth, h: window.innerHeight });

  const canonicalIssueKey = useMemo(
    () => `${work.title}::${entry.title}`.toLowerCase(),
    [work.title, entry.title]
  );

  // Load notes for this issue
  useEffect(() => {
    void fetchNotesForIssue(canonicalIssueKey).then(setAllIssueNotes);
  }, [canonicalIssueKey]);

  // Track viewport size
  useEffect(() => {
    const update = () => setViewport({ w: window.innerWidth, h: window.innerHeight });
    window.addEventListener('resize', update);
    return () => window.removeEventListener('resize', update);
  }, []);

  // Load current page (and spread partner if in two-page mode)
  useEffect(() => {
    let cancelled = false;
    setPageUrl(null);
    setSecondPageUrl(null);

    const load = async () => {
      try {
        const url = await source.loadPageUrl(currentPage);
        if (cancelled) return;
        setPageUrl(url);

        if (
          (readingMode === 'TWO_PAGE_SPREAD_LTR' || readingMode === 'TWO_PAGE_SPREAD_RTL') &&
          currentPage + 1 < source.pageCount
        ) {
          const url2 = await source.loadPageUrl(currentPage + 1);
          if (!cancelled) setSecondPageUrl(url2);
        }

        // Compute visual dHash + Smart Panel detection off the loaded image
        try {
          const img = await loadHtmlImage(url);
          if (cancelled) return;
          setImgSize({ w: img.naturalWidth, h: img.naturalHeight });
          const hash = computeDHashFromImage(img);
          if (hash) {
            setPageHashes((prev) => ({ ...prev, [currentPage]: hash }));
          }
          const detected = detectPanelsFromImage(img);
          setPanels(detected);

          if (prefs.crispInkShaderEnabled && crispCanvasRef.current) {
            renderCrispInkCanvas(crispCanvasRef.current, img, prefs.panelAiUpscaleEnabled ? 0.92 : 0.72);
          }
        } catch {
          setPanels([]);
        }
      } catch {
        // ignore page load failure
      }
    };
    void load();

    // Persist progress unless Incognito
    if (!prefs.incognitoMode) {
      void upsertEntry({
        ...entry,
        pageCount: source.pageCount,
        lastPageRead: currentPage,
        isRead: currentPage >= Math.max(0, source.pageCount - 1),
        updatedAtEpochMs: Date.now(),
      });
    }

    return () => {
      cancelled = true;
    };
  }, [currentPage, readingMode, source, prefs.crispInkShaderEnabled, prefs.panelAiUpscaleEnabled]);

  // Recompute smart panel stops
  useEffect(() => {
    if (!isReadingModeSmartPanel(readingMode) || imgSize.w === 0 || imgSize.h === 0) {
      setPanelStops([FULL_PAGE_OVERVIEW]);
      setStopIndex(0);
      return;
    }
    const stops = SmartPanelNavigationPlanner.planStops({
      panels,
      imageWidth: imgSize.w,
      imageHeight: imgSize.h,
      viewportWidth: viewport.w,
      viewportHeight: viewport.h,
      isRtl: isReadingModeRtl(readingMode),
      pageIndex: currentPage,
    });
    setPanelStops(stops);
    setStopIndex(startAtLastStop ? Math.max(0, stops.length - 1) : 0);
    setStartAtLastStop(false);
  }, [panels, imgSize, viewport, readingMode, currentPage]);

  const navigateStep = useCallback(
    (delta: 1 | -1) => {
      if (isReadingModeSmartPanel(readingMode)) {
        const res = SmartPanelNavigationPlanner.resolveStepNavigation({
          currentPage,
          pageCount: source.pageCount,
          stopIndex,
          stopCount: panelStops.length,
          delta,
        });
        if (res.type === 'stay') {
          setStopIndex(res.stopIndex);
        } else if (res.type === 'changePage') {
          setStartAtLastStop(res.startAtLastStop);
          setCurrentPage(res.pageIndex);
        }
        return;
      }
      const step =
        readingMode === 'TWO_PAGE_SPREAD_LTR' || readingMode === 'TWO_PAGE_SPREAD_RTL' ? 2 : 1;
      const next = Math.max(0, Math.min(source.pageCount - 1, currentPage + delta * step));
      if (next !== currentPage) setCurrentPage(next);
    },
    [readingMode, currentPage, source.pageCount, stopIndex, panelStops.length]
  );

  // Keyboard navigation
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (inlineDraft || selectedNote) return;
      const rtl = isReadingModeRtl(readingMode);
      if (e.key === 'ArrowRight') navigateStep(rtl ? -1 : 1);
      if (e.key === 'ArrowLeft') navigateStep(rtl ? 1 : -1);
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [navigateStep, readingMode, inlineDraft, selectedNote, onClose]);

  // Split trusted page notes vs unmatched notes
  const { matchedNotes, unmatchedNotes } = useMemo(() => {
    const currentHash = pageHashes[currentPage] ?? null;
    const matched: PageNote[] = [];
    const unmatched: PageNote[] = [];
    for (const n of allIssueNotes) {
      if (isNoteTrustedForPage(n.pageIndex, n.pageVisualHash, currentPage, currentHash)) {
        matched.push(n);
      } else if (n.pageIndex === currentPage) {
        unmatched.push(n);
      }
    }
    return { matchedNotes: matched, unmatchedNotes: unmatched };
  }, [allIssueNotes, pageHashes, currentPage]);

  const handleStageTap = (e: React.MouseEvent<HTMLDivElement>) => {
    if (inlineDraft) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const xNorm = (e.clientX - rect.left) / Math.max(1, rect.width);
    const yNorm = (e.clientY - rect.top) / Math.max(1, rect.height);

    if (placingSticky) {
      setInlineDraft({ x: Math.max(0.1, Math.min(0.9, xNorm)), y: Math.max(0.1, Math.min(0.9, yNorm)) });
      setDraftText('');
      setDraftStrokes([]);
      setPlacingSticky(false);
      return;
    }

    const rtl = isReadingModeRtl(readingMode);
    if (xNorm < 0.28) {
      navigateStep(rtl ? 1 : -1);
    } else if (xNorm > 0.72) {
      navigateStep(rtl ? -1 : 1);
    } else {
      setShowHud((v) => !v);
    }
  };

  // Hold-to-drop-and-write with Apple Pencil or finger
  const handleStagePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (inlineDraft || placingSticky) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const x = Math.max(0.1, Math.min(0.9, (e.clientX - rect.left) / Math.max(1, rect.width)));
    const y = Math.max(0.1, Math.min(0.9, (e.clientY - rect.top) / Math.max(1, rect.height)));
    longPressTimerRef.current = window.setTimeout(() => {
      setInlineDraft({ x, y });
      setDraftText('');
      setDraftStrokes([]);
      longPressTimerRef.current = null;
    }, 450);
  };

  const clearLongPress = () => {
    if (longPressTimerRef.current !== null) {
      window.clearTimeout(longPressTimerRef.current);
      longPressTimerRef.current = null;
    }
  };

  const saveInlineNote = async () => {
    if (!inlineDraft) return;
    if (!draftText.trim() && draftStrokes.length === 0) {
      setInlineDraft(null);
      return;
    }
    const note: PageNote = {
      id: `note_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
      canonicalIssueKey,
      authorId: prefs.authorId,
      authorName: prefs.authorName || 'Reader',
      pageIndex: currentPage,
      pageVisualHash: pageHashes[currentPage] ?? null,
      xNorm: inlineDraft.x,
      yNorm: inlineDraft.y,
      text: draftText.trim(),
      colorHex: draftColor,
      strokes: draftStrokes,
      createdAtEpochMs: Date.now(),
      updatedAtEpochMs: Date.now(),
    };
    await upsertNote(note);
    setAllIssueNotes((prev) => [...prev, note]);
    setInlineDraft(null);
    setDraftText('');
    setDraftStrokes([]);
  };

  const handleDeleteNote = async (noteId: string) => {
    await deleteNote(noteId);
    setAllIssueNotes((prev) => prev.filter((n) => n.id !== noteId));
  };

  const cycleVisibility = () => {
    const order: StickyNoteVisibilityMode[] = ['FULL_STICKIES', 'PINS_ONLY', 'HIDDEN'];
    const idx = order.indexOf(prefs.stickyNoteVisibilityMode);
    updatePrefs({ stickyNoteVisibilityMode: order[(idx + 1) % order.length] });
  };

  const currentPose = isReadingModeSmartPanel(readingMode)
    ? computeStopTransform(
        panelStops[stopIndex] ?? FULL_PAGE_OVERVIEW,
        imgSize.w,
        imgSize.h,
        viewport.w,
        viewport.h
      )
    : { scale: 1, tx: 0, ty: 0 };

  const bookmarked = (prefs.pageBookmarks[entry.id] ?? []).includes(currentPage);

  return (
    <div className="komnibus-reader">
      {/* Main comic page viewport */}
      <div
        ref={stageRef}
        onClick={handleStageTap}
        onPointerDown={handleStagePointerDown}
        onPointerUp={clearLongPress}
        onPointerCancel={clearLongPress}
        onPointerMove={clearLongPress}
        style={{
          position: 'relative',
          flex: 1,
          width: '100%',
          height: '100%',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          overflow: readingMode === 'WEBTOON_VERTICAL' ? 'auto' : 'hidden',
        }}
      >
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            width: '100%',
            height: '100%',
            gap: 2,
            transform: `translate(${currentPose.tx}px, ${currentPose.ty}px) scale(${currentPose.scale})`,
            transition: 'transform 0.22s ease-out',
            filter: readerCssFilter(prefs.readerColorFilter),
          }}
        >
          {pageUrl ? (
            <>
              <img
                src={pageUrl}
                alt={`Page ${currentPage + 1}`}
                style={{
                  maxWidth: secondPageUrl ? '50%' : '100%',
                  maxHeight: '100%',
                  objectFit: 'contain',
                  display: prefs.crispInkShaderEnabled ? 'none' : 'block',
                  order: readingMode === 'TWO_PAGE_SPREAD_RTL' ? 2 : 1,
                }}
              />
              {prefs.crispInkShaderEnabled && (
                <canvas
                  ref={crispCanvasRef}
                  style={{
                    maxWidth: secondPageUrl ? '50%' : '100%',
                    maxHeight: '100%',
                    objectFit: 'contain',
                    display: 'block',
                  }}
                />
              )}
              {secondPageUrl && (
                <img
                  src={secondPageUrl}
                  alt={`Page ${currentPage + 2}`}
                  style={{
                    maxWidth: '50%',
                    maxHeight: '100%',
                    objectFit: 'contain',
                    order: readingMode === 'TWO_PAGE_SPREAD_RTL' ? 1 : 2,
                  }}
                />
              )}
            </>
          ) : (
            <div style={{ color: '#94A3B8', fontSize: 14 }}>Loading page {currentPage + 1}…</div>
          )}
        </div>

        {/* Sticky Notes Overlay */}
        {prefs.stickyNoteVisibilityMode !== 'HIDDEN' &&
          matchedNotes.map((n) => (
            <button
              key={n.id}
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                setSelectedNote(n);
              }}
              style={{
                position: 'absolute',
                left: `${n.xNorm * 100}%`,
                top: `${n.yNorm * 100}%`,
                transform: 'translate(-50%, -50%)',
                border: '1.5px solid #101218',
                backgroundColor: n.colorHex || '#FEF08A',
                color: '#101218',
                borderRadius: prefs.stickyNoteVisibilityMode === 'PINS_ONLY' ? 999 : 8,
                padding: prefs.stickyNoteVisibilityMode === 'PINS_ONLY' ? 6 : '6px 8px',
                maxWidth: 160,
                boxShadow: '2px 2px 0 rgba(0,0,0,0.45)',
                cursor: 'pointer',
                textAlign: 'left',
              }}
            >
              {prefs.stickyNoteVisibilityMode === 'PINS_ONLY' ? (
                <MapPin size={14} />
              ) : (
                <div style={{ fontSize: 11, fontWeight: 700, lineHeight: 1.25 }}>
                  <div style={{ fontSize: 9, opacity: 0.7 }}>{n.authorName}</div>
                  {n.text ? n.text.slice(0, 60) : '✏️ Sketch note'}
                </div>
              )}
            </button>
          ))}

        {/* Inline Hold-to-Drop-and-Write Apple Pencil Sticky Note */}
        {inlineDraft && (
          <div
            onClick={(e) => e.stopPropagation()}
            style={{
              position: 'absolute',
              left: `${Math.min(72, Math.max(28, inlineDraft.x * 100))}%`,
              top: `${Math.min(68, Math.max(24, inlineDraft.y * 100))}%`,
              transform: 'translate(-50%, -50%)',
              width: 270,
              backgroundColor: draftColor,
              color: '#101218',
              borderRadius: 12,
              border: '2px solid #101218',
              boxShadow: '4px 4px 0 rgba(0,0,0,0.5)',
              padding: 10,
              display: 'flex',
              flexDirection: 'column',
              gap: 8,
              zIndex: 50,
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontSize: 10, fontWeight: 900 }}>APPLE PENCIL / NOTE</span>
              <div style={{ display: 'flex', gap: 4 }}>
                {STICKY_COLORS.map((c) => (
                  <button
                    key={c}
                    type="button"
                    onClick={() => setDraftColor(c)}
                    style={{
                      width: 14,
                      height: 14,
                      borderRadius: 999,
                      border: c === draftColor ? '2px solid #101218' : '1px solid #666',
                      backgroundColor: c,
                      cursor: 'pointer',
                    }}
                  />
                ))}
              </div>
            </div>
            <div style={{ background: 'rgba(255,255,255,0.45)', borderRadius: 6, border: '1px dashed rgba(16,18,24,0.4)' }}>
              <ApplePencilCanvas strokes={draftStrokes} onChange={setDraftStrokes} height={110} />
            </div>
            <input
              placeholder="Optional caption…"
              value={draftText}
              onChange={(e) => setDraftText(e.target.value)}
              style={{
                border: '1px solid rgba(16,18,24,0.35)',
                borderRadius: 6,
                padding: '6px 8px',
                fontSize: 12,
                background: 'rgba(255,255,255,0.7)',
                color: '#101218',
              }}
            />
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 6 }}>
              <button
                type="button"
                onClick={() => setInlineDraft(null)}
                style={{ border: 'none', background: 'rgba(0,0,0,0.12)', borderRadius: 6, padding: '5px 10px', fontSize: 11, fontWeight: 700, cursor: 'pointer' }}
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => void saveInlineNote()}
                style={{ border: 'none', background: '#101218', color: '#fff', borderRadius: 6, padding: '5px 12px', fontSize: 11, fontWeight: 800, cursor: 'pointer' }}
              >
                Drop Note
              </button>
            </div>
          </div>
        )}
      </div>

      {/* Placement Hint */}
      {placingSticky && (
        <div className="komnibus-toast" style={{ backgroundColor: palette.secondary, color: palette.onSecondary }}>
          Tap anywhere on the page to drop a sticky note
        </div>
      )}

      {/* Smart Panel pill when HUD is hidden */}
      {isReadingModeSmartPanel(readingMode) && !showHud && (
        <div
          style={{
            position: 'fixed',
            bottom: 'calc(18px + env(safe-area-inset-bottom))',
            left: '50%',
            transform: 'translateX(-50%)',
            backgroundColor: 'rgba(0,0,0,0.78)',
            color: '#fff',
            borderRadius: 999,
            padding: '6px 14px',
            fontSize: 11,
            fontWeight: 800,
            display: 'flex',
            alignItems: 'center',
            gap: 6,
            border: `1px solid ${palette.secondary}88`,
          }}
        >
          <Sparkles size={12} />
          {stopIndex === 0 ? 'Page' : `Panel ${stopIndex} / ${Math.max(1, panelStops.length - 1)}`} •{' '}
          {prefs.panelAiUpscaleEnabled ? 'AI HD' : 'HD'}
        </div>
      )}

      {/* Top HUD */}
      {showHud && (
        <div
          style={{
            position: 'fixed',
            top: 0,
            left: 0,
            right: 0,
            padding: 'calc(10px + env(safe-area-inset-top)) 14px 10px',
            background: 'linear-gradient(to bottom, rgba(0,0,0,0.86), rgba(0,0,0,0))',
            color: '#fff',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: 10,
          }}
        >
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: '#fff' }}
            onClick={onClose}
            aria-label="Close reader"
          >
            <ChevronLeft size={24} />
          </button>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ fontSize: 14, fontWeight: 800, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {work.title}
            </div>
            <div style={{ fontSize: 11, opacity: 0.78 }}>
              {entry.title} • {currentPage + 1} / {source.pageCount}
            </div>
          </div>
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: bookmarked ? '#FFCC00' : '#fff' }}
            onClick={() => toggleBookmark(entry.id, currentPage)}
            aria-label="Bookmark page"
          >
            <Bookmark size={20} fill={bookmarked ? '#FFCC00' : 'none'} />
          </button>
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: placingSticky ? '#FFCC00' : '#fff' }}
            onClick={() => setPlacingSticky((v) => !v)}
            aria-label="Add sticky note"
          >
            <StickyNote size={20} />
          </button>
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: '#fff' }}
            onClick={cycleVisibility}
            aria-label="Cycle sticky note visibility"
          >
            {prefs.stickyNoteVisibilityMode === 'HIDDEN' ? <EyeOff size={20} /> : <Eye size={20} />}
          </button>
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: '#fff' }}
            onClick={() => setShowSettings(true)}
            aria-label="Reader settings"
          >
            <Settings2 size={20} />
          </button>
        </div>
      )}

      {/* Bottom Scrubber + Unmatched Notes Bar */}
      {showHud && (
        <div
          style={{
            position: 'fixed',
            bottom: 0,
            left: 0,
            right: 0,
            padding: '10px 18px calc(14px + env(safe-area-inset-bottom))',
            background: 'linear-gradient(to top, rgba(0,0,0,0.88), rgba(0,0,0,0))',
            display: 'flex',
            flexDirection: 'column',
            gap: 8,
          }}
        >
          {unmatchedNotes.length > 0 && (
            <div style={{ display: 'flex', gap: 6, overflowX: 'auto' }}>
              <span style={{ fontSize: 10, fontWeight: 900, color: '#FACC15', alignSelf: 'center' }}>
                UNMATCHED:
              </span>
              {unmatchedNotes.map((n) => (
                <button
                  key={n.id}
                  type="button"
                  onClick={() => setSelectedNote(n)}
                  style={{
                    border: 'none',
                    borderRadius: 999,
                    background: '#FEF08A',
                    color: '#101218',
                    fontSize: 11,
                    fontWeight: 700,
                    padding: '4px 10px',
                    cursor: 'pointer',
                  }}
                >
                  {n.authorName}: {n.text || 'Sketch'}
                </button>
              ))}
            </div>
          )}
          <div style={{ display: 'flex', alignItems: 'center', gap: 12, color: '#fff' }}>
            <span style={{ fontSize: 11, fontWeight: 700, minWidth: 32 }}>{currentPage + 1}</span>
            <input
              type="range"
              min={0}
              max={Math.max(0, source.pageCount - 1)}
              value={currentPage}
              onChange={(e) => setCurrentPage(Number(e.target.value))}
              style={{ flex: 1, accentColor: palette.primary }}
            />
            <span style={{ fontSize: 11, fontWeight: 700, minWidth: 32, textAlign: 'right' }}>
              {source.pageCount}
            </span>
          </div>
        </div>
      )}

      {/* Reader Settings Modal */}
      {showSettings && (
        <div className="komnibus-modal-backdrop" onClick={() => setShowSettings(false)}>
          <div
            className="komnibus-modal"
            style={{ backgroundColor: palette.surface, color: palette.onBackground }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="komnibus-modal-header">
              <span style={{ fontWeight: 900, fontSize: 16 }}>Reader Settings</span>
              <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} onClick={() => setShowSettings(false)}>
                <X size={18} />
              </button>
            </div>
            <div className="komnibus-modal-body">
              <div className="komnibus-field">
                <label style={{ color: palette.onSurfaceVariant }}>Reading Mode</label>
                <select
                  className="komnibus-input"
                  value={readingMode}
                  onChange={(e) => {
                    const m = e.target.value as ReadingMode;
                    setReadingMode(m);
                    updatePrefs({ defaultReadingMode: m });
                  }}
                  style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
                >
                  {(Object.keys(READING_MODE_LABELS) as ReadingMode[]).map((m) => (
                    <option key={m} value={m}>
                      {READING_MODE_LABELS[m]}
                    </option>
                  ))}
                </select>
              </div>

              <div className="komnibus-field">
                <label style={{ color: palette.onSurfaceVariant }}>Color Filter</label>
                <select
                  className="komnibus-input"
                  value={prefs.readerColorFilter}
                  onChange={(e) => updatePrefs({ readerColorFilter: e.target.value as ReaderColorFilter })}
                  style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
                >
                  {(['NORMAL', 'SEPIA', 'GRAYSCALE', 'INVERT', 'BLUE_LIGHT'] as ReaderColorFilter[]).map((f) => (
                    <option key={f} value={f}>
                      {f.replace('_', ' ')}
                    </option>
                  ))}
                </select>
              </div>

              <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14, fontWeight: 700 }}>
                Crisp Ink Sharpening (WebGL2 CAS)
                <input
                  type="checkbox"
                  checked={prefs.crispInkShaderEnabled}
                  onChange={(e) => updatePrefs({ crispInkShaderEnabled: e.target.checked })}
                />
              </label>

              <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14, fontWeight: 700 }}>
                AI Panel HD Boost
                <input
                  type="checkbox"
                  checked={prefs.panelAiUpscaleEnabled}
                  onChange={(e) => updatePrefs({ panelAiUpscaleEnabled: e.target.checked })}
                />
              </label>

              <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14, fontWeight: 700 }}>
                Incognito Mode (don't save history)
                <input
                  type="checkbox"
                  checked={prefs.incognitoMode}
                  onChange={(e) => updatePrefs({ incognitoMode: e.target.checked })}
                />
              </label>
            </div>
          </div>
        </div>
      )}

      {/* Note Thread Sheet */}
      {selectedNote && (
        <NoteThreadSheet
          note={selectedNote}
          palette={palette}
          authorId={prefs.authorId}
          authorName={prefs.authorName || 'Reader'}
          onDelete={(id) => void handleDeleteNote(id)}
          onClose={() => setSelectedNote(null)}
        />
      )}
    </div>
  );
};
