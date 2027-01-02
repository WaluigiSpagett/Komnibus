import { unzipSync } from 'fflate';
import * as pdfjsLib from 'pdfjs-dist';

// Configure PDF.js worker via Vite-friendly CDN/ESM fallback
try {
  pdfjsLib.GlobalWorkerOptions.workerSrc = `https://cdn.jsdelivr.net/npm/pdfjs-dist@${pdfjsLib.version}/build/pdf.worker.min.mjs`;
} catch {
  // worker optional in test/jsdom
}

export interface ComicPageSource {
  readonly pageCount: number;
  loadPageUrl(index: number): Promise<string>;
  loadPageImageData?(index: number): Promise<ImageData | null>;
  computeFastFileFingerprint(): string | null;
  dispose(): void;
}

const IMAGE_EXT_RE = /\.(jpe?g|png|webp|gif|avif|bmp)$/i;

const MIME_BY_EXT: Record<string, string> = {
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  webp: 'image/webp',
  gif: 'image/gif',
  avif: 'image/avif',
  bmp: 'image/bmp',
};

function naturalCompare(a: string, b: string): number {
  return a.localeCompare(b, undefined, { numeric: true, sensitivity: 'base' });
}

export function extractImageEntriesFromZip(zipBytes: Uint8Array): { names: string[]; files: Record<string, Uint8Array> } {
  const files = unzipSync(zipBytes);
  const names = Object.keys(files)
    .filter((name) => !name.includes('__MACOSX') && !name.endsWith('/') && IMAGE_EXT_RE.test(name))
    .sort(naturalCompare);
  return { names, files };
}

export class LocalCbzPageSource implements ComicPageSource {
  private readonly files: Record<string, Uint8Array>;
  private readonly entries: string[];
  private readonly urlCache = new Map<number, string>();
  private readonly label: string;
  private readonly byteSize: number;

  public get pageCount(): number {
    return this.entries.length;
  }

  constructor(zipBytes: Uint8Array, label = 'comic.cbz') {
    const parsed = extractImageEntriesFromZip(zipBytes);
    this.files = parsed.files;
    this.entries = parsed.names;
    this.label = label;
    this.byteSize = zipBytes.byteLength;
  }

  async loadPageUrl(index: number): Promise<string> {
    if (index < 0 || index >= this.entries.length) {
      throw new Error(`Page index out of bounds: ${index}`);
    }
    const cached = this.urlCache.get(index);
    if (cached) return cached;
    const name = this.entries[index];
    const bytes = this.files[name];
    const ext = name.split('.').pop()?.toLowerCase() ?? 'jpg';
    const mime = MIME_BY_EXT[ext] ?? 'image/jpeg';
    const copy = new Uint8Array(bytes.byteLength);
    copy.set(bytes);
    const blob = new Blob([copy], { type: mime });
    const url = URL.createObjectURL(blob);
    this.urlCache.set(index, url);
    return url;
  }

  computeFastFileFingerprint(): string {
    return `cbz_${this.label.toLowerCase()}_${this.byteSize}_${this.entries.length}`;
  }

  dispose(): void {
    for (const url of this.urlCache.values()) {
      URL.revokeObjectURL(url);
    }
    this.urlCache.clear();
  }
}

export class LocalPdfPageSource implements ComicPageSource {
  private readonly doc: pdfjsLib.PDFDocumentProxy;
  private readonly urlCache = new Map<number, string>();
  private readonly label: string;
  private readonly byteSize: number;

  public get pageCount(): number {
    return this.doc.numPages;
  }

  private constructor(doc: pdfjsLib.PDFDocumentProxy, label: string, byteSize: number) {
    this.doc = doc;
    this.label = label;
    this.byteSize = byteSize;
  }

  static async open(blob: Blob, label = 'comic.pdf'): Promise<LocalPdfPageSource> {
    const buffer = await blob.arrayBuffer();
    const loadingTask = pdfjsLib.getDocument({ data: new Uint8Array(buffer) });
    const doc = await loadingTask.promise;
    return new LocalPdfPageSource(doc, label, blob.size);
  }

  async loadPageUrl(index: number): Promise<string> {
    const cached = this.urlCache.get(index);
    if (cached) return cached;
    const page = await this.doc.getPage(index + 1);
    const baseViewport = page.getViewport({ scale: 1 });
    const maxDim = Math.max(baseViewport.width, baseViewport.height, 1);
    const scale = Math.min(2.5, 2200 / maxDim);
    const viewport = page.getViewport({ scale });
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(viewport.width);
    canvas.height = Math.round(viewport.height);
    const ctx = canvas.getContext('2d');
    if (!ctx) throw new Error('Unable to create 2D canvas context for PDF page.');
    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    await page.render({ canvasContext: ctx, viewport }).promise;
    const dataUrl = canvas.toDataURL('image/jpeg', 0.92);
    this.urlCache.set(index, dataUrl);
    return dataUrl;
  }

  computeFastFileFingerprint(): string {
    return `pdf_${this.label.toLowerCase()}_${this.byteSize}_${this.doc.numPages}`;
  }

  dispose(): void {
    this.urlCache.clear();
    void this.doc.destroy();
  }
}

export class LocalFolderPageSource implements ComicPageSource {
  private readonly blobs: { name: string; blob: Blob }[];
  private readonly urlCache = new Map<number, string>();

  public get pageCount(): number {
    return this.blobs.length;
  }

  constructor(files: { name: string; blob: Blob }[]) {
    this.blobs = [...files]
      .filter((f) => IMAGE_EXT_RE.test(f.name))
      .sort((a, b) => naturalCompare(a.name, b.name));
  }

  async loadPageUrl(index: number): Promise<string> {
    const cached = this.urlCache.get(index);
    if (cached) return cached;
    const item = this.blobs[index];
    if (!item) throw new Error(`Folder page out of bounds: ${index}`);
    const url = URL.createObjectURL(item.blob);
    this.urlCache.set(index, url);
    return url;
  }

  computeFastFileFingerprint(): string {
    const total = this.blobs.reduce((acc, b) => acc + b.blob.size, 0);
    return `folder_${this.blobs.length}_${total}`;
  }

  dispose(): void {
    for (const url of this.urlCache.values()) {
      URL.revokeObjectURL(url);
    }
    this.urlCache.clear();
  }
}

export class RemoteUrlsPageSource implements ComicPageSource {
  private readonly urls: string[];
  private readonly fingerprintKey: string;

  public get pageCount(): number {
    return this.urls.length;
  }

  constructor(urls: string[], fingerprintKey: string) {
    this.urls = urls;
    this.fingerprintKey = fingerprintKey;
  }

  async loadPageUrl(index: number): Promise<string> {
    const url = this.urls[index];
    if (!url) throw new Error(`Remote page out of bounds: ${index}`);
    return url;
  }

  computeFastFileFingerprint(): string {
    return `remote_${this.fingerprintKey.toLowerCase()}_${this.urls.length}`;
  }

  dispose(): void {
    // remote URLs are managed by browser cache / service worker
  }
}

export async function generateThumbnailFromSource(source: ComicPageSource): Promise<string | null> {
  if (source.pageCount <= 0) return null;
  try {
    const url = await source.loadPageUrl(0);
    const img = await loadHtmlImage(url);
    const targetW = 300;
    const scale = targetW / Math.max(img.naturalWidth, 1);
    const targetH = Math.round(img.naturalHeight * scale);
    const canvas = document.createElement('canvas');
    canvas.width = targetW;
    canvas.height = targetH;
    const ctx = canvas.getContext('2d');
    if (!ctx) return null;
    ctx.drawImage(img, 0, 0, targetW, targetH);
    return canvas.toDataURL('image/jpeg', 0.82);
  } catch {
    return null;
  }
}

export function loadHtmlImage(url: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error(`Failed loading image: ${url}`));
    img.src = url;
  });
}
