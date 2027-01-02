import type { PanelBox, SmartPanelStop } from '../core/models';

export const FULL_PAGE_BOX: PanelBox = { left: 0, top: 0, right: 1, bottom: 1 };

export const FULL_PAGE_OVERVIEW: SmartPanelStop = {
  kind: 'overview',
  box: FULL_PAGE_BOX,
};

export function panelArea(p: PanelBox): number {
  return Math.max(0, p.right - p.left) * Math.max(0, p.bottom - p.top);
}

export class CoverAndSplashClassifier {
  /**
   * Skips zooming into covers (page 0) or artist-credited full-page splashes where zooming
   * adds no readability value.
   */
  static isCoverOrNoZoomSplash(
    panels: PanelBox[],
    pageIndex: number,
    isDoubleSpread: boolean,
    bubbleCount: number
  ): boolean {
    if (panels.length === 0) return true;
    const maxArea = Math.max(...panels.map(panelArea));
    if (pageIndex === 0 && !isDoubleSpread) {
      if (maxArea >= 0.72) return true;
      if (panels.length <= 2 && bubbleCount <= 1) return true;
    }
    if (panels.length === 1 && maxArea >= 0.8) {
      return true;
    }
    // Single dominant splash plus tiny artist-credit strip
    if (panels.length === 2 && maxArea >= 0.78) {
      const minArea = Math.min(...panels.map(panelArea));
      if (minArea < 0.08 && bubbleCount === 0) return true;
    }
    return false;
  }
}

export type StepNavResult =
  | { type: 'stay'; stopIndex: number }
  | { type: 'changePage'; pageIndex: number; startAtLastStop: boolean }
  | { type: 'boundary' };

export class SmartPanelNavigationPlanner {
  /**
   * Deduplicates overlapping panels on double-page spreads and orders stops in LTR/RTL flow.
   */
  static deduplicatePanels(panels: PanelBox[]): PanelBox[] {
    const out: PanelBox[] = [];
    for (const candidate of panels) {
      const cArea = panelArea(candidate);
      if (cArea < 0.03) continue;
      const isDup = out.some((existing) => {
        const ix1 = Math.max(candidate.left, existing.left);
        const iy1 = Math.max(candidate.top, existing.top);
        const ix2 = Math.min(candidate.right, existing.right);
        const iy2 = Math.min(candidate.bottom, existing.bottom);
        if (ix2 <= ix1 || iy2 <= iy1) return false;
        const inter = (ix2 - ix1) * (iy2 - iy1);
        const minA = Math.min(cArea, panelArea(existing));
        return minA > 0 && inter / minA > 0.68;
      });
      if (!isDup) out.push(candidate);
    }
    return out;
  }

  static sortReadingOrder(panels: PanelBox[], isRtl: boolean, isDoubleSpread: boolean): PanelBox[] {
    const sortBand = (list: PanelBox[]) =>
      [...list].sort((a, b) => {
        const rowDiff = a.top - b.top;
        const overlapY =
          Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top);
        const minH = Math.min(a.bottom - a.top, b.bottom - b.top);
        if (minH > 0 && overlapY / minH > 0.45) {
          return isRtl ? b.left - a.left : a.left - b.left;
        }
        return rowDiff;
      });

    if (!isDoubleSpread) {
      return sortBand(panels);
    }
    const leftHalf = panels.filter((p) => (p.left + p.right) / 2 < 0.5);
    const rightHalf = panels.filter((p) => (p.left + p.right) / 2 >= 0.5);
    return isRtl
      ? [...sortBand(rightHalf), ...sortBand(leftHalf)]
      : [...sortBand(leftHalf), ...sortBand(rightHalf)];
  }

  static planStops(params: {
    panels: PanelBox[];
    imageWidth: number;
    imageHeight: number;
    viewportWidth: number;
    viewportHeight: number;
    isRtl?: boolean;
    pageIndex?: number;
  }): SmartPanelStop[] {
    const {
      panels,
      imageWidth,
      imageHeight,
      isRtl = false,
      pageIndex = 1,
    } = params;
    const isDoubleSpread = imageWidth > imageHeight * 1.15;
    const deduped = this.deduplicatePanels(panels);

    if (
      CoverAndSplashClassifier.isCoverOrNoZoomSplash(
        deduped,
        pageIndex,
        isDoubleSpread,
        0
      )
    ) {
      return [FULL_PAGE_OVERVIEW];
    }

    const ordered = this.sortReadingOrder(deduped, isRtl, isDoubleSpread);
    const meaningful = ordered.filter((p) => panelArea(p) < 0.78);
    if (meaningful.length === 0) return [FULL_PAGE_OVERVIEW];

    return [
      FULL_PAGE_OVERVIEW,
      ...meaningful.map<SmartPanelStop>((box) => ({ kind: 'panel', box })),
    ];
  }

  /**
   * Resolves forward/backward tap navigation in Smart Panel mode.
   * Backwards tapping from stop 0 steps to the previous page's LAST stop.
   */
  static resolveStepNavigation(params: {
    currentPage: number;
    pageCount: number;
    stopIndex: number;
    stopCount: number;
    delta: 1 | -1;
  }): StepNavResult {
    const { currentPage, pageCount, stopIndex, stopCount, delta } = params;
    const nextStop = stopIndex + delta;
    if (nextStop >= 0 && nextStop < stopCount) {
      return { type: 'stay', stopIndex: nextStop };
    }
    const nextPage = currentPage + delta;
    if (nextPage < 0 || nextPage >= pageCount) {
      return { type: 'boundary' };
    }
    return {
      type: 'changePage',
      pageIndex: nextPage,
      startAtLastStop: delta < 0,
    };
  }
}

/**
 * Computes luminance gutter-projection panel boxes on a downscaled canvas snapshot.
 */
export function detectPanelsFromImageData(imageData: ImageData): PanelBox[] {
  const { width, height, data } = imageData;
  if (width < 40 || height < 40) return [FULL_PAGE_BOX];

  const lum = (x: number, y: number): number => {
    const idx = (y * width + x) * 4;
    return 0.299 * data[idx] + 0.587 * data[idx + 1] + 0.114 * data[idx + 2];
  };

  // Determine background gutter polarity from corners
  const cornerLums = [
    lum(2, 2),
    lum(width - 3, 2),
    lum(2, height - 3),
    lum(width - 3, height - 3),
  ];
  const avgCorner = cornerLums.reduce((a, b) => a + b, 0) / 4;
  const isLightGutter = avgCorner >= 128;

  const isGutterPixel = (v: number): boolean => (isLightGutter ? v > 232 : v < 26);

  // Horizontal gutter projection -> row bands
  const rowBands: [number, number][] = [];
  let inBand = false;
  let bandStart = 0;
  for (let y = 0; y < height; y++) {
    let gutterCount = 0;
    for (let x = 0; x < width; x++) {
      if (isGutterPixel(lum(x, y))) gutterCount++;
    }
    const isRowGutter = gutterCount / width > 0.9;
    if (!isRowGutter && !inBand) {
      inBand = true;
      bandStart = y;
    } else if (isRowGutter && inBand) {
      inBand = false;
      if (y - bandStart > height * 0.08) rowBands.push([bandStart, y]);
    }
  }
  if (inBand && height - bandStart > height * 0.08) rowBands.push([bandStart, height]);

  const boxes: PanelBox[] = [];
  for (const [y0, y1] of rowBands) {
    const bandH = y1 - y0;
    let inCol = false;
    let colStart = 0;
    for (let x = 0; x < width; x++) {
      let gutterCount = 0;
      for (let y = y0; y < y1; y++) {
        if (isGutterPixel(lum(x, y))) gutterCount++;
      }
      const isColGutter = gutterCount / Math.max(1, bandH) > 0.9;
      if (!isColGutter && !inCol) {
        inCol = true;
        colStart = x;
      } else if (isColGutter && inCol) {
        inCol = false;
        if (x - colStart > width * 0.12) {
          boxes.push({
            left: Math.max(0, colStart / width),
            top: Math.max(0, y0 / height),
            right: Math.min(1, x / width),
            bottom: Math.min(1, y1 / height),
          });
        }
      }
    }
    if (inCol && width - colStart > width * 0.12) {
      boxes.push({
        left: Math.max(0, colStart / width),
        top: Math.max(0, y0 / height),
        right: 1,
        bottom: Math.min(1, y1 / height),
      });
    }
  }

  return boxes.length > 0 ? boxes : [FULL_PAGE_BOX];
}

export function detectPanelsFromImage(img: HTMLImageElement): PanelBox[] {
  const maxW = 240;
  const scale = maxW / Math.max(1, img.naturalWidth);
  const w = Math.max(40, Math.round(img.naturalWidth * scale));
  const h = Math.max(40, Math.round(img.naturalHeight * scale));
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  if (!ctx) return [FULL_PAGE_BOX];
  try {
    ctx.drawImage(img, 0, 0, w, h);
    const data = ctx.getImageData(0, 0, w, h);
    return detectPanelsFromImageData(data);
  } catch {
    // Tainted cross-origin image cannot be pixel-scanned; fall back to full page
    return [FULL_PAGE_BOX];
  }
}

export function computeStopTransform(
  stop: SmartPanelStop,
  imageW: number,
  imageH: number,
  viewportW: number,
  viewportH: number
): { scale: number; tx: number; ty: number } {
  if (stop.kind === 'overview' || imageW <= 0 || imageH <= 0 || viewportW <= 0 || viewportH <= 0) {
    return { scale: 1, tx: 0, ty: 0 };
  }
  const fitScale = Math.min(viewportW / imageW, viewportH / imageH);
  const renderedW = imageW * fitScale;
  const renderedH = imageH * fitScale;
  const bw = Math.max(0.1, stop.box.right - stop.box.left);
  const bh = Math.max(0.1, stop.box.bottom - stop.box.top);
  const panelW = renderedW * bw;
  const panelH = renderedH * bh;
  const scale = Math.min(3.2, Math.max(1, Math.min(viewportW / panelW, viewportH / panelH) * 0.92));
  const cx = (stop.box.left + stop.box.right) / 2 - 0.5;
  const cy = (stop.box.top + stop.box.bottom) / 2 - 0.5;
  return {
    scale,
    tx: -cx * renderedW * scale,
    ty: -cy * renderedH * scale,
  };
}
