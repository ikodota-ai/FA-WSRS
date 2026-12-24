export type ResizeHandle = 'nw' | 'n' | 'ne' | 'e' | 'se' | 's' | 'sw' | 'w';

export interface LabelElementGeometry {
  x: number;
  y: number;
  w: number;
  h: number;
}

type ResizableElement = LabelElementGeometry & { type: string };

function clamp(value: number, min: number, max: number) {
  return Math.min(max, Math.max(min, value));
}

function roundMm(value: number) {
  return Math.round(value * 10) / 10;
}

export function resizeLabelElement(
  element: ResizableElement,
  handle: ResizeHandle,
  deltaX: number,
  deltaY: number,
  labelWidth: number,
  labelHeight: number
): LabelElementGeometry {
  if (element.type === 'qrcode') {
    return resizeQrCode(element, handle, deltaX, deltaY, labelWidth, labelHeight);
  }

  const isItemBarcode = element.type === 'itemBarcode';
  const minWidth = isItemBarcode ? 15 : 1;
  const minHeight = isItemBarcode ? 5 : 1;
  const right = element.x + element.w;
  const bottom = element.y + element.h;
  let left = element.x;
  let top = element.y;
  let nextRight = right;
  let nextBottom = bottom;

  if (handle.includes('e')) {
    nextRight = clamp(right + deltaX, left + minWidth, labelWidth);
  }
  if (handle.includes('w')) {
    left = clamp(element.x + deltaX, 0, right - minWidth);
  }
  if (handle.includes('s')) {
    nextBottom = clamp(bottom + deltaY, top + minHeight, labelHeight);
  }
  if (handle.includes('n')) {
    top = clamp(element.y + deltaY, 0, bottom - minHeight);
  }

  return {
    x: roundMm(left),
    y: roundMm(top),
    w: roundMm(nextRight - left),
    h: roundMm(nextBottom - top)
  };
}

function resizeQrCode(
  element: ResizableElement,
  handle: ResizeHandle,
  deltaX: number,
  deltaY: number,
  labelWidth: number,
  labelHeight: number
): LabelElementGeometry {
  const fixedRight = element.x + element.w;
  const fixedBottom = element.y + element.h;
  const signedDeltaX = handle.includes('w') ? -deltaX : deltaX;
  const signedDeltaY = handle.includes('n') ? -deltaY : deltaY;
  let desiredSize = element.w;

  if (handle.includes('e') || handle.includes('w')) {
    desiredSize = element.w + signedDeltaX;
  }
  if (handle.includes('n') || handle.includes('s')) {
    desiredSize = handle.includes('e') || handle.includes('w') ? Math.max(desiredSize, element.h + signedDeltaY) : element.h + signedDeltaY;
  }

  const maxSize = Math.min(handle.includes('w') ? fixedRight : labelWidth - element.x, handle.includes('n') ? fixedBottom : labelHeight - element.y);
  const size = roundMm(clamp(desiredSize, 5, Math.max(5, maxSize)));
  const x = roundMm(handle.includes('w') ? fixedRight - size : element.x);
  const y = roundMm(handle.includes('n') ? fixedBottom - size : element.y);
  return { x, y, w: size, h: size };
}
