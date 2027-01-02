/**
 * WebGL2 Contrast Adaptive Sharpening (CAS) shader — web equivalent of iOS CrispInk.metal
 * and Android AGSL Crisp Ink shader.
 */
const VERT_SRC = `#version 300 es
in vec2 aPos;
out vec2 vUv;
void main() {
  vUv = aPos * 0.5 + 0.5;
  vUv.y = 1.0 - vUv.y;
  gl_Position = vec4(aPos, 0.0, 1.0);
}`;

const FRAG_SRC = `#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uTex;
uniform vec2 uTexSize;
uniform float uSharpness;
out vec4 outColor;

void main() {
  vec2 px = 1.0 / max(uTexSize, vec2(1.0));
  vec3 a = texture(uTex, vUv + vec2(-px.x, -px.y)).rgb;
  vec3 b = texture(uTex, vUv + vec2(0.0, -px.y)).rgb;
  vec3 c = texture(uTex, vUv + vec2(px.x, -px.y)).rgb;
  vec3 d = texture(uTex, vUv + vec2(-px.x, 0.0)).rgb;
  vec3 e = texture(uTex, vUv).rgb;
  vec3 f = texture(uTex, vUv + vec2(px.x, 0.0)).rgb;
  vec3 g = texture(uTex, vUv + vec2(-px.x, px.y)).rgb;
  vec3 h = texture(uTex, vUv + vec2(0.0, px.y)).rgb;
  vec3 i = texture(uTex, vUv + vec2(px.x, px.y)).rgb;

  vec3 mn = min(min(min(d, e), min(f, b)), h);
  vec3 mx = max(max(max(d, e), max(f, b)), h);
  mn += min(min(min(mn, a), min(c, g)), i);
  mx += max(max(max(mx, a), max(c, g)), i);

  vec3 amp = clamp(min(mn, 2.0 - mx) / max(mx, vec3(1e-4)), 0.0, 1.0);
  amp = sqrt(amp);
  vec3 peak = -1.0 / mix(vec3(8.0), vec3(5.0), uSharpness);
  vec3 w = amp * peak;
  vec3 res = (b * w + d * w + f * w + h * w + e) / (4.0 * w + 1.0);
  outColor = vec4(clamp(res, 0.0, 1.0), 1.0);
}`;

function compileShader(gl: WebGL2RenderingContext, type: number, src: string): WebGLShader | null {
  const s = gl.createShader(type);
  if (!s) return null;
  gl.shaderSource(s, src);
  gl.compileShader(s);
  if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) {
    gl.deleteShader(s);
    return null;
  }
  return s;
}

export function renderCrispInkCanvas(
  canvas: HTMLCanvasElement,
  img: HTMLImageElement,
  sharpness = 0.72
): boolean {
  const gl = canvas.getContext('webgl2', { antialias: true, preserveDrawingBuffer: false });
  if (!gl) return false;

  const vs = compileShader(gl, gl.VERTEX_SHADER, VERT_SRC);
  const fs = compileShader(gl, gl.FRAGMENT_SHADER, FRAG_SRC);
  if (!vs || !fs) return false;

  const prog = gl.createProgram();
  if (!prog) return false;
  gl.attachShader(prog, vs);
  gl.attachShader(prog, fs);
  gl.linkProgram(prog);
  if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) return false;

  canvas.width = img.naturalWidth;
  canvas.height = img.naturalHeight;
  gl.viewport(0, 0, canvas.width, canvas.height);

  const buf = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, buf);
  gl.bufferData(
    gl.ARRAY_BUFFER,
    new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]),
    gl.STATIC_DRAW
  );

  const posLoc = gl.getAttribLocation(prog, 'aPos');
  gl.useProgram(prog);
  gl.enableVertexAttribArray(posLoc);
  gl.vertexAttribPointer(posLoc, 2, gl.FLOAT, false, 0, 0);

  const tex = gl.createTexture();
  gl.bindTexture(gl.TEXTURE_2D, tex);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
  try {
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, img);
  } catch {
    return false;
  }

  gl.uniform2f(gl.getUniformLocation(prog, 'uTexSize'), img.naturalWidth, img.naturalHeight);
  gl.uniform1f(gl.getUniformLocation(prog, 'uSharpness'), Math.max(0, Math.min(1, sharpness)));
  gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
  return true;
}

export function readerCssFilter(filterName: string): string {
  switch (filterName) {
    case 'SEPIA':
      return 'sepia(0.85)';
    case 'GRAYSCALE':
      return 'grayscale(1)';
    case 'INVERT':
      return 'invert(1) hue-rotate(180deg)';
    case 'BLUE_LIGHT':
      return 'sepia(0.32) saturate(0.9) brightness(0.94)';
    default:
      return 'none';
  }
}
