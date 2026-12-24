import { describe, expect, it } from 'vitest';
import { resizeLabelElement } from './labelDesignGeometry';

const label = { widthMm: 40, heightMm: 30 };

describe('resizeLabelElement', () => {
  it('resizes the south-east edge while keeping the top-left anchor', () => {
    const result = resizeLabelElement({ type: 'productCode', x: 2, y: 3, w: 10, h: 4 }, 'se', 5, 2, label.widthMm, label.heightMm);

    expect(result).toEqual({ x: 2, y: 3, w: 15, h: 6 });
  });

  it('keeps the opposite edge fixed when resizing from north-west', () => {
    const result = resizeLabelElement({ type: 'productCode', x: 10, y: 10, w: 10, h: 5 }, 'nw', 2, 1, label.widthMm, label.heightMm);

    expect(result).toEqual({ x: 12, y: 11, w: 8, h: 4 });
  });

  it('keeps a QR code square and enforces its 5mm minimum', () => {
    const result = resizeLabelElement({ type: 'qrcode', x: 2, y: 2, w: 10, h: 10 }, 'se', -20, -20, label.widthMm, label.heightMm);

    expect(result).toEqual({ x: 2, y: 2, w: 5, h: 5 });
  });

  it('anchors a QR code at the opposite corner and clamps it inside the label', () => {
    const result = resizeLabelElement({ type: 'qrcode', x: 20, y: 15, w: 10, h: 10 }, 'se', 100, 100, label.widthMm, label.heightMm);

    expect(result).toEqual({ x: 20, y: 15, w: 15, h: 15 });
  });

  it('enforces item barcode minimum dimensions', () => {
    const result = resizeLabelElement({ type: 'itemBarcode', x: 2, y: 2, w: 20, h: 10 }, 'se', -20, -20, label.widthMm, label.heightMm);

    expect(result).toEqual({ x: 2, y: 2, w: 15, h: 5 });
  });
});
