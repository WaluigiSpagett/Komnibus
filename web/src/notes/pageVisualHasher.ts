/**
 * Filtered 9x8 difference hash (dHash) matching Android/iOS PageVisualHasher.
 * Allows sticky notes to stay anchored to the exact comic page even across different
 * scan releases or issue page offsets.
 */
export function computePageDHash(gray9x8: number[]): bigint {
  if (gray9x8.length < 72) return 0n;
  let hash = 0n;
  for (let row = 0; row < 8; row++) {
    for (let col = 0; col < 8; col++) {
      const left = gray9x8[row * 9 + col];
      const right = gray9x8[row * 9 + col + 1];
      if (left > right) {
        const bit = BigInt(row * 8 + col);
        hash |= 1n << bit;
      }
    }
  }
  return hash;
}

export function computeDHashFromImage(img: HTMLImageElement): string | null {
  try {
    const canvas = document.createElement('canvas');
    canvas.width = 9;
    canvas.height = 8;
    const ctx = canvas.getContext('2d');
    if (!ctx) return null;
    ctx.drawImage(img, 0, 0, 9, 8);
    const { data } = ctx.getImageData(0, 0, 9, 8);
    const gray: number[] = [];
    for (let i = 0; i < 72; i++) {
      const off = i * 4;
      gray.push(0.299 * data[off] + 0.587 * data[off + 1] + 0.114 * data[off + 2]);
    }
    return computePageDHash(gray).toString(16).padStart(16, '0');
  } catch {
    return null;
  }
}

export function hammingDistance(aHex: string, bHex: string): number {
  let x = BigInt(`0x${aHex.replace(/^0x/i, '') || '0'}`) ^ BigInt(`0x${bHex.replace(/^0x/i, '') || '0'}`);
  let dist = 0;
  while (x > 0n) {
    dist += Number(x & 1n);
    x >>= 1n;
  }
  return dist;
}

export function isNoteTrustedForPage(
  notePageIndex: number,
  noteVisualHash: string | null | undefined,
  currentPageIndex: number,
  currentVisualHash: string | null | undefined,
  maxHammingDistance = 12
): boolean {
  if (noteVisualHash && currentVisualHash) {
    return hammingDistance(noteVisualHash, currentVisualHash) <= maxHammingDistance;
  }
  return notePageIndex === currentPageIndex;
}
