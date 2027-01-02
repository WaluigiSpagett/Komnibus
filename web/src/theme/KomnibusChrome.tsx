import React from 'react';
import type { AppVisualStyle, KomnibusPaletteSpec } from '../core/models';
import { Plus } from 'lucide-react';

export const ComicPaperBackdrop: React.FC<{
  palette: KomnibusPaletteSpec;
  style: AppVisualStyle;
  eInkMode: boolean;
}> = ({ palette, style, eInkMode }) => {
  if (eInkMode || style === 'CLEAN_MATERIAL') {
    return (
      <div
        className="komnibus-backdrop"
        style={{ backgroundColor: palette.background }}
      />
    );
  }
  const dotColor = palette.isDark
    ? `${palette.primary}38`
    : `${palette.primary}22`;
  const washTop = palette.isDark
    ? `radial-gradient(ellipse 90% 45% at 50% 0%, ${palette.primary}1F, transparent 70%)`
    : `radial-gradient(ellipse 90% 42% at 50% 0%, ${palette.primary}18, transparent 70%)`;
  return (
    <div
      className="komnibus-backdrop"
      style={{
        backgroundColor: palette.background,
        backgroundImage: `${washTop}, radial-gradient(${dotColor} 1.45px, transparent 1.6px)`,
        backgroundSize: '100% 100%, 16px 16px',
      }}
    />
  );
};

export const KomnibusPageTitleBadge: React.FC<{
  title: string;
  tag: string;
  palette: KomnibusPaletteSpec;
  style: AppVisualStyle;
}> = ({ title, tag, palette, style }) => {
  const isComic = style === 'COMIC_HERO';
  return (
    <div className="komnibus-title-badge-row">
      <div
        className="komnibus-title-badge"
        style={{
          backgroundColor: palette.primary,
          color: palette.onPrimary,
          border: isComic ? `2px solid ${palette.isDark ? palette.secondary : '#101218'}` : 'none',
          boxShadow: isComic
            ? palette.isDark
              ? `2px 2px 0 ${palette.primary}55`
              : '2px 2px 0 #101218'
            : 'none',
        }}
      >
        {title.toUpperCase()}
      </div>
      <div
        className="komnibus-issue-tag"
        style={{
          backgroundColor: palette.isDark ? palette.elevated : palette.secondary,
          color: palette.isDark ? palette.secondary : palette.onSecondary,
          border: isComic
            ? `1.5px solid ${palette.isDark ? palette.secondary : '#101218'}`
            : `1px solid ${palette.outline}`,
          boxShadow: isComic && !palette.isDark ? '1.5px 1.5px 0 #101218' : 'none',
        }}
      >
        {tag}
      </div>
    </div>
  );
};

export const KomnibusSectionHeader: React.FC<{
  title: string;
  palette: KomnibusPaletteSpec;
  style: AppVisualStyle;
  actionLabel?: string;
  onAction?: () => void;
}> = ({ title, palette, style, actionLabel, onAction }) => {
  return (
    <div className="komnibus-section-header">
      <div className="komnibus-section-title-wrap">
        <span
          className="komnibus-section-bar"
          style={{ backgroundColor: palette.primary }}
        />
        <span
          className="komnibus-section-title"
          style={{ color: palette.onBackground }}
        >
          {title.toUpperCase()}
        </span>
      </div>
      {actionLabel && onAction && (
        <button
          type="button"
          className="komnibus-section-action"
          style={{ color: palette.isDark ? palette.secondary : palette.primary }}
          onClick={onAction}
        >
          {actionLabel.toUpperCase()}
        </button>
      )}
    </div>
  );
};

export const KomnibusCard: React.FC<{
  palette: KomnibusPaletteSpec;
  style: AppVisualStyle;
  children: React.ReactNode;
  className?: string;
  padding?: string;
  onClick?: () => void;
}> = ({ palette, style, children, className = '', padding, onClick }) => {
  const isComic = style === 'COMIC_HERO';
  const dotBg =
    isComic && !palette.isDark
      ? `radial-gradient(${palette.primary}12 1.1px, transparent 1.2px)`
      : 'none';
  return (
    <div
      className={`komnibus-card ${className}`}
      onClick={onClick}
      style={{
        backgroundColor: palette.surface,
        backgroundImage: dotBg,
        backgroundSize: '14px 14px',
        border: isComic
          ? `1.5px solid ${palette.isDark ? `${palette.primary}88` : '#101218'}`
          : `1px solid ${palette.outline}`,
        boxShadow: isComic && !palette.isDark ? '2.5px 2.5px 0 rgba(16,18,24,0.82)' : 'none',
        padding: padding ?? undefined,
        cursor: onClick ? 'pointer' : undefined,
      }}
    >
      {children}
    </div>
  );
};

export const KomnibusEmptyCard: React.FC<{
  icon: React.ReactNode;
  title: string;
  subtitle: string;
  buttonLabel?: string;
  palette: KomnibusPaletteSpec;
  style: AppVisualStyle;
  onButton?: () => void;
}> = ({ icon, title, subtitle, buttonLabel, palette, style, onButton }) => {
  const isComic = style === 'COMIC_HERO';
  return (
    <KomnibusCard palette={palette} style={style} padding="30px 24px" className="komnibus-empty-card">
      <div
        className="komnibus-empty-icon-box"
        style={{
          backgroundColor: palette.isDark ? palette.primary : palette.secondary,
          color: palette.isDark ? palette.onPrimary : palette.primary,
          border: isComic && !palette.isDark ? '2px solid #101218' : 'none',
        }}
      >
        {icon}
      </div>
      <h3 className="komnibus-empty-title" style={{ color: palette.onBackground }}>
        {title.toUpperCase()}
      </h3>
      <p className="komnibus-empty-subtitle" style={{ color: palette.onSurfaceVariant }}>
        {subtitle}
      </p>
      {buttonLabel && onButton && (
        <button
          type="button"
          className="komnibus-primary-btn"
          style={{
            backgroundColor: palette.primary,
            color: palette.onPrimary,
          }}
          onClick={onButton}
        >
          {buttonLabel.toUpperCase()}
        </button>
      )}
    </KomnibusCard>
  );
};

export const KomnibusChip: React.FC<{
  label: string;
  active: boolean;
  palette: KomnibusPaletteSpec;
  onClick: () => void;
  icon?: React.ReactNode;
}> = ({ label, active, palette, onClick, icon }) => {
  return (
    <button
      type="button"
      className="komnibus-chip"
      onClick={onClick}
      style={{
        backgroundColor: active
          ? palette.isDark
            ? `${palette.primary}38`
            : `${palette.secondary}55`
          : palette.surface,
        color: active ? palette.onBackground : palette.onSurfaceVariant,
        border: `1px solid ${active ? palette.primary : `${palette.outline}66`}`,
      }}
    >
      {icon}
      <span>{label}</span>
    </button>
  );
};

export const KomnibusFab: React.FC<{
  palette: KomnibusPaletteSpec;
  onClick: () => void;
  ariaLabel?: string;
}> = ({ palette, onClick, ariaLabel = 'Add' }) => (
  <button
    type="button"
    className="komnibus-fab"
    aria-label={ariaLabel}
    onClick={onClick}
    style={{
      backgroundColor: palette.primary,
      color: palette.onPrimary,
    }}
  >
    <Plus size={24} strokeWidth={2.8} />
  </button>
);
