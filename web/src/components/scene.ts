"use client";

// Draws the space behind the books: the wall, the wood of every compartment, the tops and the sides
// of the books, and the fireworks, with all the light on them (tools/render/reference). One canvas
// that lies on the page behind the books and is a little higher than what the reader sees of it
// (Space.tsx). The graphics processor does the work: what stands still is told to it once, and while
// the page scrolls it only hears where the eye is.
//
// It draws what the stylesheet draws for a shelf that stands still (globals.css, "the bookcase"),
// with the same numbers. Where there is no WebGL the stylesheet's bookcase stays.

import type { ShellName, Triple } from "@/lib/light";
import { CASE_DEPTH, EYE_AWAY, SHELLS, WALL_NIGHT, glow } from "@/lib/light";
import { GLOWING, mixed, starsOf } from "@/lib/fireworks";
import type { FaceName, LightPicture } from "@/lib/lightwork";
import { fill, soften } from "@/lib/lightwork";
import type { Room, Standing } from "@/lib/room";
import { TUCKED, depthOf, facingSides, footprint, isBook, showsRight, sideColour, topPlanes } from "@/lib/room";
import { channels } from "@/lib/shelf";
import { TIMBER, TIMBER_LENGTH, cutsOf } from "@/lib/wood";

/** How the room and its wall look, from the theme (lib/theme.ts). */
export interface SceneLook {
  wall: string;
  tile: number;
  /** The sky takes no shade, no shadow, no night and no light. */
  open: boolean;
  dark: boolean;
  night: boolean;
  timber: Triple;
  dim: number;
}

/** The light of one group on a compartment, as the graphics processor has it: a picture for each face, and what the tops and the sides of the books get. */
export interface SceneLight {
  /** Its strength now, 0 to 1. */
  strength: () => number;
  pictures: Partial<Record<FaceName, { texture: WebGLTexture; rect: [number, number, number, number] }>>;
  tops: (Triple | null)[];
  sides: (Triple | null)[];
}

/** A compartment, ready to be drawn. */
export interface SceneRoom {
  room: Room;
  shape: WebGLVertexArrayObject;
  buffers: WebGLBuffer[];
  /** The faces: where each begins in the buffer; and the depth of the books behind them, with the book and the face each four points belong to, and the layer it is drawn in: the sides, over them the tops, and last the book that leans. */
  faces: { name: "wall" | "ceiling" | "floor" | "left" | "right"; from: number }[];
  depth: { from: number; count: number; of: { book: number; top: boolean; shows: boolean; layer: 0 | 1 | 2 }[] };
  lit: WebGLBuffer;
  litNow: string;
  /** How far each point is lifted with the book it belongs to, when that is pulled out of its row. */
  up: WebGLBuffer;
  upNow: string;
  shadows: { wall: WebGLTexture; floor: WebGLTexture };
  /** Confetti on the floor. */
  extra: { from: number; count: number };
}

/** A burst as it is drawn: where its middle is seen on the shelf area, and how old it is. */
export interface SceneBurst {
  shell: ShellName;
  seed: number;
  x: number;
  y: number;
  t: number;
  /** No flash: a burst that stands still. */
  still: boolean;
  /** Only every other star: a slower device. */
  half: boolean;
}

/** What is drawn: which part of the shelf area the canvas covers, and where the eye is in it. */
export interface View {
  x: number;
  y: number;
  width: number;
  height: number;
  eyeX: number;
  eyeY: number;
  /** Where the wall picture begins: the left edge of the area, and this far down. */
  crown: number;
}

/** So many lights are added on one face: the steady ones, two flames and three bursts. */
export const LIGHTS = 6;
/** So long a new wall fades in, in milliseconds. */
const WALL_FADE = 200;
/** How much of the night of New Year lies on a wall. The sky has its own. */
const nightOn = (look: SceneLook): number => (look.night && !look.open ? WALL_NIGHT[look.dark ? "dark" : "light"] : 0);
const NIGHT = "vec3(6.0, 7.0, 16.0) / 255.0";

const PLACE = `
uniform vec4 uView;
uniform vec2 uEye;
vec4 place(vec3 p) {
  float w = (${EYE_AWAY}.0 - p.z) / ${EYE_AWAY}.0;
  vec2 seen = uEye * w + (p.xy - uEye);
  vec2 at = (seen - uView.xy * w) / uView.zw * 2.0 - w;
  return vec4(at.x, -at.y, 0.0, w);
}`;

const FACE_VERTEX = `#version 300 es
layout(location = 0) in vec3 aPlace;
layout(location = 1) in vec2 aFace;
uniform vec2 uRoom;
out vec2 vFace;
${PLACE}
void main() {
  vFace = aFace;
  gl_Position = place(vec3(aPlace.xy + uRoom, aPlace.z));
}`;

// A face: its picture, the light and the dark of the room on it, and then the lamps.
const FACE_FRAGMENT = `#version 300 es
precision highp float;
in vec2 vFace;
out vec4 colour;
uniform int uKind;
uniform sampler2D uPicture;
uniform vec4 uPiece;
uniform vec2 uStrip;
uniform vec3 uTimber;
uniform vec2 uSize;
uniform float uDim;
uniform float uNight;
uniform float uShade;
uniform float uFade;
uniform sampler2D uShadow;
uniform int uLights;
uniform sampler2D uLight[${LIGHTS}];
uniform vec4 uRect[${LIGHTS}];
uniform float uStrength[${LIGHTS}];

vec3 lamp(sampler2D picture, vec4 rect, float strength) {
  vec2 at = (vFace / uSize - rect.xy) / rect.zw;
  if (strength <= 0.0 || at.x < 0.0 || at.y < 0.0 || at.x > 1.0 || at.y > 1.0) return vec3(0.0);
  return strength * (1.0 / (1.0 - texture(picture, at).rgb) - 1.0);
}

vec3 over(vec3 under, vec4 veil) {
  return veil.rgb + under * (1.0 - veil.a);
}

float fade(float at, float reach) {
  return clamp(1.0 - at / reach, 0.0, 1.0);
}

void main() {
  vec2 at = (uPiece.xy + vFace) * uPiece.zw;
  vec3 c;
  if (uKind == 0) {
    c = mix(texture(uPicture, at).rgb, ${NIGHT}, uNight);
    float dark = 0.88 * (1.0 - 0.5 * fade(vFace.y, 53.2)) * (1.0 - 0.32 * fade(vFace.x, 37.0)) * (1.0 - 0.44 * fade(uSize.x - vFace.x, 41.6)) * (1.0 - 0.42 * fade(uSize.y - vFace.y, 20.8));
    // In the dark of the room the shadows of its own light are weaker.
    dark *= 1.0 - texture(uShadow, vFace / uSize).r * (1.0 - uDim);
    c *= mix(1.0, dark, uShade);
  } else {
    if (uKind < 3) at.y = clamp(at.y, uStrip.x, uStrip.y);
    else at.x = clamp(at.x, uStrip.x, uStrip.y);
    c = texture(uPicture, at).rgb * uTimber;
    float into = uKind < 3 ? vFace.y / ${CASE_DEPTH}.0 : vFace.x / ${CASE_DEPTH}.0;
    if (uKind == 1) c *= 1.0 - mix(0.40, 0.72, into);
    else if (uKind == 2) {
      if (into < 0.318) c = over(c, mix(vec4(vec3(1.0, 0.933, 0.824) * 0.10, 0.10), vec4(0.0, 0.0, 0.0, 0.10), into / 0.318));
      else c *= 1.0 - mix(0.10, 0.52, (into - 0.318) / 0.682);
      c *= 1.0 - texture(uShadow, vFace / uSize).r;
    } else if (uKind == 3) c *= 1.0 - mix(0.24, 0.58, into);
    else c = over(c, mix(vec4(vec3(1.0, 0.925, 0.804) * 0.06, 0.06), vec4(0.0, 0.0, 0.0, 0.42), into));
    c = mix(c, ${NIGHT}, uDim);
  }
  vec3 light = vec3(0.0);
  ${Array.from({ length: LIGHTS }, (_, i) => `if (uLights > ${i}) light += lamp(uLight[${i}], uRect[${i}], uStrength[${i}]);`).join("\n  ")}
  colour = vec4(min(c * (1.0 + min(light, vec3(2.846))), 1.0), 1.0) * uFade;
}`;

const DEPTH_VERTEX = `#version 300 es
layout(location = 0) in vec3 aPlace;
layout(location = 1) in vec2 aFace;
layout(location = 2) in vec3 aColour;
layout(location = 3) in vec2 aKind;
layout(location = 4) in vec3 aLit;
layout(location = 5) in float aUp;
uniform vec2 uRoom;
uniform float uLift;
out vec2 vFace;
flat out vec3 vColour;
flat out vec2 vKind;
flat out vec3 vLit;
${PLACE}
void main() {
  vFace = aFace;
  vColour = aColour;
  vKind = aKind;
  vLit = aLit;
  gl_Position = place(vec3(aPlace.xy + uRoom - vec2(0.0, uLift + aUp), aPlace.z));
}`;

// The top of a book is its cover with the pages between, the side is its cover running into the dark.
// Into the depth both are counted from 0 to 1. The pages of a book by its spine are seen as fine
// lines; those of one that shows its cover lie the other way, too close together to be told apart.
const DEPTH_FRAGMENT = `#version 300 es
precision highp float;
in vec2 vFace;
flat in vec3 vColour;
flat in vec2 vKind;
flat in vec3 vLit;
out vec4 colour;
uniform float uDim;
uniform float uRise;
uniform float uPixel;
void main() {
  vec3 c = vColour;
  float into = vFace.y;
  if (vKind.x < 0.5) {
    c *= 0.7;
    vec2 fine = fwidth(vFace);
    float edge = min(vFace.x, vKind.y - vFace.x) - 1.6;
    // Its cover shows around the pages: in front of them 0.9 pixels of the page wide, behind them 0.6.
    float before = vFace.y / max(fine.y, 0.0001) - 0.9 / uPixel;
    float behind = (1.0 - vFace.y) / max(fine.y, 0.0001) - 0.6 / uPixel;
    float pages = clamp(edge / max(fine.x, 0.001) + 0.5, 0.0, 1.0) * clamp(min(before, behind) + 0.5, 0.0, 1.0);
    vec3 paper = into < 0.2 ? mix(vec3(140.0, 126.0, 98.0), vec3(222.0, 209.0, 178.0), into / 0.2) : mix(vec3(222.0, 209.0, 178.0), vec3(168.0, 153.0, 122.0), (into - 0.2) / 0.8);
    float beside = abs(mod(vFace.x - 1.6, 2.2) - 1.1);
    float line = clamp((0.175 - beside) / max(fine.x, 0.001) + 0.5, 0.0, 1.0) * min(1.0, 0.35 / max(fine.x, 0.35));
    paper = mix(paper / 255.0, vec3(90.0, 74.0, 50.0) / 255.0, vKind.x < 0.1 ? 0.30 * line : 0.0475);
    c = mix(c, paper, pages);
  } else if (vKind.x < 1.5) c *= mix(0.62, 0.26, into);
  // Confetti is bright paper: the dark of the room takes less of it.
  c = mix(c, ${NIGHT}, vKind.x > 1.5 ? uDim * 0.4 : uDim);
  colour = vec4(c * (1.0 + min(vLit, vec3(2.846))) * uRise, uRise);
}`;

const SPARK_VERTEX = `#version 300 es
layout(location = 0) in vec2 aCorner;
layout(location = 1) in vec4 aStar;
layout(location = 2) in vec2 aPiece;
uniform vec4 uView;
uniform vec2 uCentre;
uniform float uT;
uniform vec4 uShell;
uniform vec3 uTrail;
uniform vec3 uHot;
uniform vec3 uTo;
uniform float uPixel;
out vec2 vAt;
flat out vec2 vEnd;
flat out vec4 vColour;
flat out float vWide;

vec2 where(float u) {
  float e = (1.0 - exp(-uShell.x * u)) / uShell.x;
  return aStar.xy * e + vec2(0.0, 1.9 * uShell.y * (u - e) / uShell.x);
}

void main() {
  float seg = uTrail.y;
  float k = aPiece.x;
  float u1 = uT - uTrail.x * k / seg;
  bool out1 = uT > aStar.z || (uT > aStar.z * 0.62 && sin(uT * 38.0 + aStar.w) < -0.2);
  if (u1 <= 0.0 || out1) {
    gl_Position = vec4(2.0, 2.0, 0.0, 1.0);
    return;
  }
  vec2 a = where(max(0.0, uT - uTrail.x * (k + 1.0) / seg));
  vec2 b = where(u1);
  float f = 1.0 - k / seg;
  float wide = uTrail.z * (0.35 + 0.65 * f) * (aPiece.y > 0.5 ? 4.2 : 1.0);
  float strong = (aPiece.y > 0.5 ? 0.10 : 0.95) * f * f * pow(max(0.0, 1.0 - uT / uShell.z), 0.55);
  // A line thinner than a point of the screen is as much fainter.
  float drawn = max(wide, uPixel);
  vColour = vec4(mix(uHot, uTo, 1.0 - f * f), strong * wide / drawn);
  vWide = drawn * 0.5;
  vec2 along = b - a;
  float length1 = max(length(along), 0.001);
  along /= length1;
  vec2 across = vec2(-along.y, along.x);
  float reach = vWide + uPixel;
  vAt = vec2(aCorner.x < 0.0 ? -reach : length1 + reach, aCorner.y * reach);
  vEnd = vec2(length1, 0.0);
  vec2 seen = uCentre + a + along * vAt.x + across * vAt.y;
  vec2 at = (seen - uView.xy) / uView.zw * 2.0 - 1.0;
  gl_Position = vec4(at.x, -at.y, 0.0, 1.0);
}`;

const SPARK_FRAGMENT = `#version 300 es
precision highp float;
in vec2 vAt;
flat in vec2 vEnd;
flat in vec4 vColour;
flat in float vWide;
uniform float uPixel;
out vec4 colour;
void main() {
  float d = length(vec2(vAt.x - clamp(vAt.x, 0.0, vEnd.x), vAt.y)) - vWide;
  float a = clamp(0.5 - d / uPixel, 0.0, 1.0) * vColour.a;
  colour = vec4(vColour.rgb * a, 0.0);
}`;

const HAZE_VERTEX = `#version 300 es
layout(location = 0) in vec2 aCorner;
uniform vec4 uView;
uniform vec3 uDisc;
out vec2 vAt;
void main() {
  vAt = aCorner;
  vec2 at = (uDisc.xy + aCorner * uDisc.z - uView.xy) / uView.zw * 2.0 - 1.0;
  gl_Position = vec4(at.x, -at.y, 0.0, 1.0);
}`;

// Three colours from the middle outwards, the second at uSecond of the way.
const HAZE_FRAGMENT = `#version 300 es
precision highp float;
in vec2 vAt;
uniform vec4 uInner;
uniform vec4 uMiddle;
uniform vec4 uOuter;
uniform float uSecond;
out vec4 colour;
void main() {
  float r = length(vAt);
  if (r >= 1.0) discard;
  vec4 c = r < uSecond ? mix(vec4(uInner.rgb * uInner.a, uInner.a), vec4(uMiddle.rgb * uMiddle.a, uMiddle.a), r / uSecond) : mix(vec4(uMiddle.rgb * uMiddle.a, uMiddle.a), vec4(uOuter.rgb * uOuter.a, uOuter.a), (r - uSecond) / (1.0 - uSecond));
  colour = vec4(c.rgb, 0.0);
}`;

const FLAME_VERTEX = `#version 300 es
layout(location = 0) in vec2 aCorner;
uniform vec4 uView;
uniform vec4 uBox;
out vec2 vAt;
void main() {
  vAt = aCorner * 0.5 + 0.5;
  vec2 at = (uBox.xy + vAt * uBox.zw - uView.xy) / uView.zw * 2.0 - 1.0;
  gl_Position = vec4(at.x, -at.y, 0.0, 1.0);
}`;

// Two pictures of the loop, the one going, the other coming.
const FLAME_FRAGMENT = `#version 300 es
precision highp float;
in vec2 vAt;
uniform sampler2D uPicture;
uniform vec4 uFrames;
uniform float uComing;
out vec4 colour;
void main() {
  vec3 c = mix(texture(uPicture, (uFrames.xy + vAt) * 0.25).rgb, texture(uPicture, (uFrames.zw + vAt) * 0.25).rgb, uComing);
  colour = vec4(c, 0.0);
}`;

interface Program {
  program: WebGLProgram;
  at: Record<string, WebGLUniformLocation | null>;
}

type Picture = { texture: WebGLTexture; width: number; height: number };

const rgb = (hex: string): Triple => (hex.startsWith("#") ? (channels(hex).map((c) => c / 255) as Triple) : [0, 0, 0]);

export class Scene {
  readonly canvas: HTMLCanvasElement;
  private readonly gl: WebGL2RenderingContext;
  private readonly faces: Program;
  private readonly depth: Program;
  private readonly sparks: Program;
  private readonly haze: Program;
  private readonly flame: Program;
  private readonly corners: WebGLBuffer;
  private readonly shells = new Map<string, { shape: WebGLVertexArrayObject; count: number; buffer: WebGLBuffer }>();
  private readonly pictures = new Map<string, Picture>();
  private readonly coming = new Map<string, Promise<void>>();
  private wanted: SceneLook | null = null;
  private readonly blank: WebGLTexture;
  private hazeShape: WebGLVertexArrayObject;
  private look: SceneLook | null = null;
  /** The look before this one, while the new wall fades in over the old one, and when it began to. */
  private leaving: SceneLook | null = null;
  private turned = 0;
  /** How often a texture was sent to the graphics processor, for the tests: scrolling sends none. */
  sent = 0;

  static make(canvas: HTMLCanvasElement): Scene | null {
    try {
      const gl = canvas.getContext("webgl2", { alpha: false, antialias: true, depth: false, stencil: false, powerPreference: "low-power" });
      return gl ? new Scene(canvas, gl) : null;
    } catch {
      return null;
    }
  }

  private constructor(canvas: HTMLCanvasElement, gl: WebGL2RenderingContext) {
    this.canvas = canvas;
    this.gl = gl;
    this.faces = this.program(FACE_VERTEX, FACE_FRAGMENT, ["uView", "uEye", "uRoom", "uKind", "uPicture", "uPiece", "uStrip", "uTimber", "uSize", "uDim", "uNight", "uShade", "uFade", "uShadow", "uLights", "uLight[0]", "uRect[0]", "uStrength[0]"]);
    this.depth = this.program(DEPTH_VERTEX, DEPTH_FRAGMENT, ["uView", "uEye", "uRoom", "uLift", "uDim", "uRise", "uPixel"]);
    this.sparks = this.program(SPARK_VERTEX, SPARK_FRAGMENT, ["uView", "uCentre", "uT", "uShell", "uTrail", "uHot", "uTo", "uPixel"]);
    this.haze = this.program(HAZE_VERTEX, HAZE_FRAGMENT, ["uView", "uDisc", "uInner", "uMiddle", "uOuter", "uSecond"]);
    this.flame = this.program(FLAME_VERTEX, FLAME_FRAGMENT, ["uView", "uBox", "uPicture", "uFrames", "uComing"]);
    this.corners = this.buffer(new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]));
    this.hazeShape = gl.createVertexArray()!;
    gl.bindVertexArray(this.hazeShape);
    gl.bindBuffer(gl.ARRAY_BUFFER, this.corners);
    gl.enableVertexAttribArray(0);
    gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
    gl.bindVertexArray(null);
    this.blank = this.texture(1, 1, new Uint8Array([0]), false);
    gl.useProgram(this.faces.program);
    // The picture, the shadows, and the lights behind them.
    gl.uniform1i(this.faces.at.uPicture, 0);
    gl.uniform1i(this.faces.at.uShadow, 1);
    gl.uniform1iv(this.faces.at["uLight[0]"], Int32Array.from({ length: LIGHTS }, (_, i) => i + 2));
    for (let unit = 0; unit < LIGHTS + 2; unit++) {
      gl.activeTexture(gl.TEXTURE0 + unit);
      gl.bindTexture(gl.TEXTURE_2D, this.blank);
    }
    gl.enable(gl.BLEND);
  }

  get lost(): boolean {
    return this.gl.isContextLost();
  }

  // ---- what it is made of ----

  private program(vertex: string, fragment: string, names: string[]): Program {
    const { gl } = this;
    const program = gl.createProgram()!;
    for (const [type, source] of [
      [gl.VERTEX_SHADER, vertex],
      [gl.FRAGMENT_SHADER, fragment],
    ] as const) {
      const shader = gl.createShader(type)!;
      gl.shaderSource(shader, source);
      gl.compileShader(shader);
      gl.attachShader(program, shader);
    }
    gl.linkProgram(program);
    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(program) || gl.getAttachedShaders(program)?.map((s) => gl.getShaderInfoLog(s)).join("\n"));
    return { program, at: Object.fromEntries(names.map((name) => [name, gl.getUniformLocation(program, name)])) };
  }

  private buffer(data: Float32Array, often = false): WebGLBuffer {
    const { gl } = this;
    const buffer = gl.createBuffer()!;
    gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
    gl.bufferData(gl.ARRAY_BUFFER, data, often ? gl.DYNAMIC_DRAW : gl.STATIC_DRAW);
    return buffer;
  }

  /** A small texture of bytes: one a point for a shadow, four for a light. */
  private texture(width: number, height: number, data: Uint8Array | Uint8ClampedArray, colour: boolean): WebGLTexture {
    const { gl } = this;
    const texture = gl.createTexture()!;
    this.sent++;
    gl.activeTexture(gl.TEXTURE0);
    gl.bindTexture(gl.TEXTURE_2D, texture);
    gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1);
    if (colour) gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, width, height, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array(data.buffer, data.byteOffset, data.byteLength));
    else gl.texImage2D(gl.TEXTURE_2D, 0, gl.R8, width, height, 0, gl.RED, gl.UNSIGNED_BYTE, data);
    for (const wrap of [gl.TEXTURE_WRAP_S, gl.TEXTURE_WRAP_T]) gl.texParameteri(gl.TEXTURE_2D, wrap, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    return texture;
  }

  /** Loads a picture that repeats, with its smaller copies, so that it is calm where it is seen small. It is fetched once: whoever asks for it while it is on its way waits with the first. */
  private load(address: string): Promise<void> {
    let coming = this.coming.get(address);
    if (!coming) {
      this.coming.set(address, (coming = this.fetch(address)));
      // One that did not come may be asked for again.
      coming.catch(() => this.coming.delete(address));
    }
    return coming;
  }

  private async fetch(address: string): Promise<void> {
    // Decoded beside the page: an element would be decoded on the spot when the graphics processor gets
    // it. The stylesheet asks for the same pictures first, so they are taken as they have just come.
    const answer = await fetch(address, { cache: "force-cache" });
    if (!answer.ok) throw new Error(address);
    const image = await createImageBitmap(await answer.blob());
    const { gl } = this;
    const texture = gl.createTexture()!;
    gl.activeTexture(gl.TEXTURE0);
    gl.bindTexture(gl.TEXTURE_2D, texture);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB8, gl.RGB, gl.UNSIGNED_BYTE, image);
    gl.generateMipmap(gl.TEXTURE_2D);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
    const fine = gl.getExtension("EXT_texture_filter_anisotropic");
    if (fine) gl.texParameterf(gl.TEXTURE_2D, fine.TEXTURE_MAX_ANISOTROPY_EXT, Math.min(8, gl.getParameter(fine.MAX_TEXTURE_MAX_ANISOTROPY_EXT)));
    this.pictures.set(address, { texture, width: image.width, height: image.height });
    image.close();
  }

  /** Takes on a look. Resolves when its pictures are there; until then the scene goes on with the look it had. */
  async dress(look: SceneLook): Promise<void> {
    this.wanted = look;
    await Promise.all([look.wall, FACES, PANELS, FLAME].map((address) => this.load(address)));
    if (this.lost) return;
    // Another look may have been asked for while its pictures were on their way.
    if (this.wanted === look) {
      if (this.look && this.look.wall !== look.wall) {
        this.leaving = this.look;
        this.turned = performance.now();
      }
      this.look = look;
    }
    this.clear();
  }

  /** Lets go of every wall that hangs no more. */
  private clear(): void {
    for (const [address, picture] of this.pictures) {
      if ([FACES, PANELS, FLAME, this.look?.wall, this.leaving?.wall, this.wanted?.wall].includes(address)) continue;
      this.gl.deleteTexture(picture.texture);
      this.pictures.delete(address);
      this.coming.delete(address);
    }
  }

  /** Whether a new wall is still fading in. */
  get turning(): boolean {
    return this.leaving !== null;
  }

  get ready(): boolean {
    return this.look !== null && !this.lost;
  }

  // ---- a compartment ----

  /** Builds a compartment: its faces, the depth of its books and its shadows. */
  build(room: Room, confetti: { x: number; deep: number; colour: string; strip: boolean; angle: number }[]): SceneRoom {
    const { gl } = this;
    const { wide, high } = room;
    // Every point: x, y, z; where on its face; its colour; what it is and how wide.
    const points: number[] = [];
    const quad = (corners: [number, number, number][], on: [number, number][], colour: Triple = [0, 0, 0], kind = 0, size = 0) => {
      const from = points.length / 10;
      corners.forEach((corner, i) => points.push(...corner, ...on[i], ...colour, kind, size));
      return from;
    };
    const far = -CASE_DEPTH;
    // Each face reaches a little under the next, so that no gap shows where they meet.
    const m = 4;
    const faces: SceneRoom["faces"] = [
      { name: "wall", from: quad([[-m, -m, far], [wide + m, -m, far], [-m, high + m, far], [wide + m, high + m, far]], [[-m, -m], [wide + m, -m], [-m, high + m], [wide + m, high + m]]) },
      { name: "ceiling", from: quad([[-m, 0, 0], [wide + m, 0, 0], [-m, 0, far], [wide + m, 0, far]], [[-m, 0], [wide + m, 0], [-m, CASE_DEPTH], [wide + m, CASE_DEPTH]]) },
      { name: "floor", from: quad([[-m, high, 0], [wide + m, high, 0], [-m, high, far], [wide + m, high, far]], [[-m, 0], [wide + m, 0], [-m, CASE_DEPTH], [wide + m, CASE_DEPTH]]) },
    ];
    if (room.eye > 0) faces.push({ name: "left", from: quad([[0, 0, 0], [0, 0, far], [0, high, 0], [0, high, far]], [[0, 0], [CASE_DEPTH, 0], [0, high], [CASE_DEPTH, high]]) });
    if (room.eye < wide) faces.push({ name: "right", from: quad([[wide, 0, 0], [wide, 0, far], [wide, high, 0], [wide, high, far]], [[0, 0], [CASE_DEPTH, 0], [0, high], [CASE_DEPTH, high]]) });

    const extra = { from: points.length / 10, count: 0 };
    for (const piece of confetti) {
      const [w, d] = piece.strip ? [2, 2.6] : [1.5, 2.2];
      const slant = piece.strip ? Math.tan((piece.angle * Math.PI) / 180) * d * 0.6 : 0;
      // Paper does not lie quite flat: its far edge is curled up a little.
      const [front, back, curl] = [-Math.max(0, piece.deep - d), -(piece.deep + d), high - 1.6];
      quad([[piece.x - w - slant, high, front], [piece.x + w - slant, high, front], [piece.x - w + slant, curl, back], [piece.x + w + slant, curl, back]], [[0, 0], [0, 0], [0, 0], [0, 0]], rgb(piece.colour), 2);
      extra.count++;
    }

    const depth: SceneRoom["depth"] = { from: points.length / 10, count: 0, of: [] };
    /** Turns a point of a leaning book on its lower left corner. */
    const turned = (thing: Standing, x: number, y: number): [number, number] => {
      if (thing.lean === 0) return [x, y];
      const [dx, dy] = [x - thing.x, y - high];
      const [c, s] = [Math.cos(thing.lean), Math.sin(thing.lean)];
      return [thing.x + dx * c + dy * s, high - dx * s + dy * c];
    };
    // The corners of a top and of a side go round one way as long as the eye sees them from
    // outside, and the other way from inside: those are left out (stand, below).
    const side = (book: number, right: boolean, shows: boolean, layer: 0 | 2) => {
      const thing = room.things[book];
      const back = -depthOf(thing);
      const x = right ? thing.x + thing.w - TUCKED : thing.x + TUCKED;
      const [a, b] = [turned(thing, x, high - thing.h), turned(thing, x, high)];
      const corners: [number, number, number][] = right ? [[...b, 0], [...b, back], [...a, 0], [...a, back]] : [[...a, 0], [...a, back], [...b, 0], [...b, back]];
      quad(corners, [[0, 0], [0, 1], [0, 0], [0, 1]], rgb(sideColour(thing, right)), 1);
      depth.of.push({ book, top: false, shows, layer });
    };
    const top = (book: number, layer: 1 | 2) => {
      const thing = room.things[book];
      const back = -depthOf(thing);
      const w = thing.w - 2 * TUCKED;
      const [a, b] = [turned(thing, thing.x + TUCKED, high - thing.h), turned(thing, thing.x + TUCKED + w, high - thing.h)];
      quad([[...a, 0], [...b, 0], [...a, back], [...b, back]], [[0, 0], [w, 0], [0, 1], [w, 1]], rgb(thing.colour ?? "#000000"), thing.kind === "cover" ? 0.2 : 0, w);
      depth.of.push({ book, top: true, shows: true, layer });
    };
    // A side that the book next to it hides is there as well: it shows when its book is pulled out.
    for (const face of facingSides(room)) side(face.book, face.right, face.shows, 0);
    for (const plane of topPlanes(room)) plane.books.forEach((book) => top(book, 1));
    room.things.forEach((thing, i) => {
      if (thing.lean === 0 || thing.away) return;
      side(i, showsRight(room, thing), true, 2);
      top(i, 2);
    });
    depth.count = depth.of.length;

    const shape = gl.createVertexArray()!;
    gl.bindVertexArray(shape);
    const buffer = this.buffer(new Float32Array(points));
    for (const [at, size, from] of [
      [0, 3, 0],
      [1, 2, 3],
      [2, 3, 5],
      [3, 2, 8],
    ]) {
      gl.enableVertexAttribArray(at);
      gl.vertexAttribPointer(at, size, gl.FLOAT, false, 40, from * 4);
    }
    const lit = this.buffer(new Float32Array((points.length / 10) * 3), true);
    gl.enableVertexAttribArray(4);
    gl.vertexAttribPointer(4, 3, gl.FLOAT, false, 0, 0);
    const ups = new Float32Array(points.length / 10);
    ups.set(liftsOf(depth, new Map()), depth.from);
    const up = this.buffer(ups, true);
    gl.enableVertexAttribArray(5);
    gl.vertexAttribPointer(5, 1, gl.FLOAT, false, 0, 0);
    const order = gl.createBuffer()!;
    gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, order);
    gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, trianglesOf(Array.from({ length: points.length / 40 }, (_, i) => i)), gl.DYNAMIC_DRAW);
    gl.bindVertexArray(null);
    return { room, shape, buffers: [buffer, lit, up, order], faces, depth, lit, litNow: "", up, upNow: "", shadows: this.shadows(room), extra };
  }

  /**
   * Lifts the depth of the books that are pulled out of their row by as much as [up] says, as the
   * stylesheet lifts their fronts. The side of such a book shows where the one next to it hid it,
   * and the head that is higher now is drawn over the lower ones. Told only where it changed, and
   * nothing else of the compartment is touched: not its shadows and not its light.
   */
  private pull(made: SceneRoom, up: ReadonlyMap<number, number>): void {
    const { gl } = this;
    const { room, depth } = made;
    gl.bindBuffer(gl.ARRAY_BUFFER, made.up);
    gl.bufferSubData(gl.ARRAY_BUFFER, depth.from * 4, liftsOf(depth, up));
    const head = ({ book }: { book: number }) => room.things[book].h + (up.get(book) ?? 0);
    const order = depth.of
      .map((of, n) => ({ ...of, n }))
      .sort((a, b) => a.layer - b.layer || (a.layer === 1 ? head(a) - head(b) : 0))
      .map(({ n }) => depth.from / 4 + n);
    gl.bufferSubData(gl.ELEMENT_ARRAY_BUFFER, (depth.from / 4) * 12, trianglesOf(order));
  }

  /** The soft shadows of the room's own light: of the books on the wall, and of everything on the floor, both to the right. */
  private shadows(room: Room): SceneRoom["shadows"] {
    const { wide, high } = room;
    const across = Math.max(2, Math.round(wide / 3));
    const down = Math.max(2, Math.round(high / 3));
    const wall = new Float32Array(across * down);
    for (const thing of room.things) {
      if (!isBook(thing) || thing.away) continue;
      const [x0, x1, y0] = [thing.x + 16, thing.x + thing.w + 16, high - thing.h + 14];
      fill([[x0, y0], [x1, y0], [x1, high + 40], [x0, high + 40]], across, down, wide, high, (at, covered) => (wall[at] = Math.min(1, wall[at] + covered)));
    }
    soften(wall, across, down, 8 / 3, 8 / 3);
    const deep = 62;
    const floor = new Float32Array(across * deep);
    for (const thing of room.things) {
      if (thing.away) continue;
      const b = footprint(thing);
      fill([[b.x0 - 1, b.d0 - 8], [b.x1 + 6, b.d0 - 5], [b.x1 + 13, b.d1], [b.x0 + 4, b.d1]], across, deep, wide, CASE_DEPTH, (at, covered) => (floor[at] = Math.max(floor[at], covered)));
    }
    soften(floor, across, deep, 1, 3);
    const bytes = (values: Float32Array, most: number) => {
      const out = new Uint8Array(values.length);
      for (let i = 0; i < out.length; i++) out[i] = 255 * most * values[i] + 0.5;
      return out;
    };
    return { wall: this.texture(across, down, bytes(wall, 0.5), false), floor: this.texture(across, deep, bytes(floor, 0.6), false) };
  }

  /** Forgets a compartment. */
  drop(made: SceneRoom): void {
    const { gl } = this;
    gl.deleteVertexArray(made.shape);
    made.buffers.forEach((buffer) => gl.deleteBuffer(buffer));
    gl.deleteTexture(made.shadows.wall);
    gl.deleteTexture(made.shadows.floor);
  }

  // ---- light ----

  /** Sends the pictures of a light to the graphics processor. */
  shine(pictures: Partial<Record<FaceName, LightPicture>>, tops: (Triple | null)[], sides: (Triple | null)[], strength: () => number): SceneLight {
    const light: SceneLight = { strength, pictures: {}, tops, sides };
    for (const name of ["wall", "ceiling", "floor", "left", "right"] as const) {
      const picture = pictures[name];
      if (picture) light.pictures[name] = { texture: this.texture(picture.width, picture.height, picture.data, true), rect: [picture.x, picture.y, picture.w, picture.h] };
    }
    return light;
  }

  darken(light: SceneLight): void {
    for (const picture of Object.values(light.pictures)) this.gl.deleteTexture(picture.texture);
  }

  // ---- a frame ----

  /** Draws the wall, then every compartment of [rooms] cut to its opening. */
  draw(view: View, rooms: { made: SceneRoom; left: number; top: number; wall: { x: number; y: number }; lift: number; up: ReadonlyMap<number, number>; lights: SceneLight[]; flames: { x: number; y: number }[] }[], bursts: SceneBurst[], rise: number, seconds: number): void {
    const { gl, look, canvas } = this;
    if (!look || this.lost) return;
    const wall = this.pictures.get(look.wall);
    const wood = this.pictures.get(FACES);
    const panels = this.pictures.get(PANELS);
    if (!wall || !wood || !panels) return;
    const sharp = canvas.width / view.width;
    const seen = [view.x, view.y, view.width, view.height] as const;
    gl.viewport(0, 0, canvas.width, canvas.height);
    gl.disable(gl.SCISSOR_TEST);
    gl.disable(gl.BLEND);
    const { at } = this.faces;
    const set = () => {
      gl.useProgram(this.faces.program);
      gl.uniform4f(at.uView, ...seen);
      gl.uniform2f(at.uEye, view.eyeX, view.eyeY);
    };
    set();
    gl.uniform3f(at.uTimber, ...look.timber);
    gl.uniform1f(at.uDim, look.dim);
    gl.uniform1f(at.uFade, 1);
    // A new wall comes over the old one in 200 milliseconds: both hang, the old one below.
    const share = this.leaving ? Math.min(1, (performance.now() - this.turned) / WALL_FADE) : 1;
    const before = this.leaving && this.pictures.get(this.leaving.wall);
    if (this.leaving && (share === 1 || !before)) {
      this.leaving = null;
      this.clear();
    }
    const walls = [...(this.leaving && before ? [{ look: this.leaving, picture: before, fade: 1 }] : []), { look, picture: wall, fade: this.leaving ? share : 1 }];

    // The wall behind everything, as large as what is seen of it.
    for (const { look: hung, picture, fade } of walls) {
      this.fade(fade);
      this.behind(view, picture, hung);
    }
    this.fade(1);

    gl.enable(gl.SCISSOR_TEST);
    for (const { made, left, top, wall: piece, lift, up, lights, flames } of rooms) {
      const { room } = made;
      // The opening, out to the next whole points: the wood in front of it covers what is too much.
      const x0 = Math.floor((left - view.x) * sharp);
      const x1 = Math.ceil((left + room.wide - view.x) * sharp);
      const y0 = Math.floor((top - view.y) * sharp);
      const y1 = Math.ceil((top + room.high - view.y) * sharp);
      if (y1 <= 0 || y0 >= canvas.height) continue;
      gl.scissor(x0, canvas.height - y1, x1 - x0, y1 - y0);
      gl.bindVertexArray(made.shape);
      set();
      gl.uniform2f(at.uRoom, left, top);
      const cuts = cutsOf(room.number);
      const strengths = lights.map((light) => light.strength());
      /** Tells the shader which lights fall on a face. The sky takes none. */
      const shine = (name: FaceName, open = false) => {
        let n = 0;
        if (!open) {
          lights.forEach((light, i) => {
            const picture = light.pictures[name];
            if (!picture || strengths[i] <= 0.003 || n >= LIGHTS) return;
            gl.activeTexture(gl.TEXTURE2 + n);
            gl.bindTexture(gl.TEXTURE_2D, picture.texture);
            RECTS.set(picture.rect, n * 4);
            STRENGTHS[n++] = strengths[i];
          });
        }
        gl.uniform1i(at.uLights, n);
        if (n > 0) {
          gl.uniform4fv(at["uRect[0]"], RECTS);
          gl.uniform1fv(at["uStrength[0]"], STRENGTHS);
        }
      };
      for (const face of made.faces) {
        const { name, from } = face;
        const paint = () => gl.drawElements(gl.TRIANGLES, 6, gl.UNSIGNED_SHORT, (from / 4) * 12);
        gl.activeTexture(gl.TEXTURE0);
        if (name === "wall") {
          gl.uniform1i(at.uKind, 0);
          gl.uniform2f(at.uSize, room.wide, room.high);
          this.shadow(made.shadows.wall);
          for (const { look: hung, picture, fade } of walls) {
            gl.activeTexture(gl.TEXTURE0);
            gl.bindTexture(gl.TEXTURE_2D, picture.texture);
            gl.uniform4f(at.uPiece, piece.x, piece.y, 1 / hung.tile, 1 / hung.tile);
            gl.uniform1f(at.uShade, hung.open ? 0 : 1);
            gl.uniform1f(at.uNight, nightOn(hung));
            shine("wall", hung.open);
            this.fade(fade);
            paint();
          }
          this.fade(1);
          // The bursts burn between the wall and everything else.
          if (bursts.length > 0) {
            this.burn(view, bursts, sharp, top, room.high);
            gl.bindVertexArray(made.shape);
            set();
          }
          continue;
        } else if (name === "ceiling" || name === "floor") {
          // A face whose far edge is less than a pixel from its front one is not seen.
          const below = name === "floor" ? top + room.high - view.eyeY : view.eyeY - top;
          if (below < 5) continue;
          const cut = cuts[name];
          const strips = TIMBER.faces.strips;
          gl.bindTexture(gl.TEXTURE_2D, wood.texture);
          gl.uniform1i(at.uKind, name === "ceiling" ? 1 : 2);
          gl.uniform4f(at.uPiece, cut.along, cut.strip * CASE_DEPTH, 1 / TIMBER_LENGTH, 1 / (strips * CASE_DEPTH));
          gl.uniform2f(at.uStrip, (cut.strip + 0.006) / strips, (cut.strip + 0.994) / strips);
          gl.uniform2f(at.uSize, room.wide, CASE_DEPTH);
          this.shadow(name === "floor" ? made.shadows.floor : this.blank);
        } else {
          const cut = cuts[name];
          const strips = TIMBER.panels.strips;
          gl.bindTexture(gl.TEXTURE_2D, panels.texture);
          gl.uniform1i(at.uKind, name === "left" ? 3 : 4);
          gl.uniform4f(at.uPiece, cut.strip * CASE_DEPTH, cut.along, 1 / (strips * CASE_DEPTH), 1 / TIMBER_LENGTH);
          gl.uniform2f(at.uStrip, (cut.strip + 0.006) / strips, (cut.strip + 0.994) / strips);
          gl.uniform2f(at.uSize, CASE_DEPTH, room.high);
          this.shadow(this.blank);
        }
        shine(name);
        paint();
      }
      const pulled = up.size === 0 ? "" : [...up].join();
      if (pulled !== made.upNow) {
        made.upNow = pulled;
        this.pull(made, up);
      }
      if (made.depth.count + made.extra.count > 0) this.stand(view, made, left, top, lift, lights, strengths, rise);
      for (const { x, y } of flames) this.flicker(view, left + x, top + y - lift, seconds + x);
    }
    gl.disable(gl.SCISSOR_TEST);
    gl.bindVertexArray(null);
  }

  /** What is drawn next covers what is there by so much. */
  private fade(share: number): void {
    const { gl } = this;
    gl.uniform1f(this.faces.at.uFade, share);
    if (share < 1) {
      gl.enable(gl.BLEND);
      gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
    } else gl.disable(gl.BLEND);
  }

  private shadow(texture: WebGLTexture): void {
    const { gl } = this;
    gl.activeTexture(gl.TEXTURE1);
    gl.bindTexture(gl.TEXTURE_2D, texture);
  }

  private wallShape: { shape: WebGLVertexArrayObject; buffer: WebGLBuffer } | null = null;

  /** The wall as far as the canvas reaches: no shade, no light. */
  private behind(view: View, wall: Picture, look: SceneLook): void {
    const { gl } = this;
    const { at } = this.faces;
    if (!this.wallShape) {
      const shape = gl.createVertexArray()!;
      gl.bindVertexArray(shape);
      const buffer = this.buffer(new Float32Array(20), true);
      gl.enableVertexAttribArray(0);
      gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 20, 0);
      gl.enableVertexAttribArray(1);
      gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 20, 12);
      this.wallShape = { shape, buffer };
    }
    gl.bindVertexArray(this.wallShape.shape);
    gl.bindBuffer(gl.ARRAY_BUFFER, this.wallShape.buffer);
    // The part of the wall that is seen: larger than the canvas by as much as it is farther away.
    const w = (EYE_AWAY + CASE_DEPTH) / EYE_AWAY;
    const xs = [view.x, view.x + view.width].map((x) => view.eyeX + (x - view.eyeX) * w);
    const ys = [view.y, view.y + view.height].map((y) => view.eyeY + (y - view.eyeY) * w);
    gl.bufferSubData(gl.ARRAY_BUFFER, 0, new Float32Array([ys[0], ys[1]].flatMap((y) => xs.flatMap((x) => [x, y, -CASE_DEPTH, x, y - view.crown]))));
    gl.activeTexture(gl.TEXTURE0);
    gl.bindTexture(gl.TEXTURE_2D, wall.texture);
    this.shadow(this.blank);
    gl.uniform2f(at.uRoom, 0, 0);
    gl.uniform1i(at.uKind, 0);
    gl.uniform1i(at.uLights, 0);
    gl.uniform1f(at.uShade, 0);
    gl.uniform1f(at.uNight, nightOn(look));
    gl.uniform4f(at.uPiece, 0, 0, 1 / look.tile, 1 / look.tile);
    gl.uniform2f(at.uSize, 1, 1);
    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
  }

  /** The tops and the sides of the books, and the confetti, which lies on the floor. */
  private stand(view: View, made: SceneRoom, left: number, top: number, lift: number, lights: SceneLight[], strengths: number[], rise: number): void {
    const { gl, look } = this;
    const { at } = this.depth;
    // Each takes one value of light, all lights together. It is told only where it changed.
    const key = lights.length === 0 ? "" : strengths.map((s) => Math.round(s * 100)).join() + lights.length;
    if (key !== made.litNow) {
      made.litNow = key;
      const values = new Float32Array(made.depth.count * 12);
      made.depth.of.forEach(({ book, top: isTop }, n) => {
        const sum = [0, 0, 0];
        lights.forEach((light, i) => {
          const lit = (isTop ? light.tops : light.sides)[book];
          if (lit) for (let c = 0; c < 3; c++) sum[c] += strengths[i] * (255 / (255 - lit[c]) - 1);
        });
        for (let p = 0; p < 4; p++) values.set(sum, n * 12 + p * 3);
      });
      gl.bindBuffer(gl.ARRAY_BUFFER, made.lit);
      gl.bufferSubData(gl.ARRAY_BUFFER, made.depth.from * 12, values);
    }
    gl.useProgram(this.depth.program);
    gl.uniform4f(at.uView, view.x, view.y, view.width, view.height);
    gl.uniform2f(at.uEye, view.eyeX, view.eyeY);
    gl.uniform2f(at.uRoom, left, top);
    gl.uniform1f(at.uDim, look!.dim);
    gl.uniform1f(at.uPixel, view.width / gl.canvas.width);
    if (made.extra.count > 0) {
      gl.uniform1f(at.uLift, 0);
      gl.uniform1f(at.uRise, 1);
      gl.drawElements(gl.TRIANGLES, made.extra.count * 6, gl.UNSIGNED_SHORT, (made.extra.from / 4) * 12);
    }
    if (made.depth.count > 0 && rise > 0) {
      if (rise < 1) {
        gl.enable(gl.BLEND);
        gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
      }
      gl.uniform1f(at.uLift, lift);
      gl.uniform1f(at.uRise, rise);
      // The top of a book above the eye is not seen, and lies in front of its side.
      gl.enable(gl.CULL_FACE);
      gl.drawElements(gl.TRIANGLES, made.depth.count * 6, gl.UNSIGNED_SHORT, (made.depth.from / 4) * 12);
      gl.disable(gl.CULL_FACE);
      if (rise < 1) gl.disable(gl.BLEND);
    }
  }

  /** A flame with its foot at (x, y): 12 by 22 pixels, twelve pictures a second, added to what is behind it. */
  private flicker(view: View, x: number, y: number, seconds: number): void {
    const picture = this.pictures.get(FLAME);
    if (!picture) return;
    const { gl } = this;
    const { at } = this.flame;
    const frame = (seconds * 12) % 16;
    const cell = (n: number) => [n % 4, Math.floor(n / 4)] as const;
    gl.useProgram(this.flame.program);
    gl.bindVertexArray(this.hazeShape);
    gl.activeTexture(gl.TEXTURE0);
    gl.bindTexture(gl.TEXTURE_2D, picture.texture);
    gl.uniform4f(at.uView, view.x, view.y, view.width, view.height);
    gl.uniform4f(at.uBox, x - 6, y - 19, 12, 22);
    gl.uniform4f(at.uFrames, ...cell(Math.floor(frame)), ...cell((Math.floor(frame) + 1) % 16));
    gl.uniform1f(at.uComing, frame % 1);
    gl.enable(gl.BLEND);
    gl.blendFunc(gl.ONE, gl.ONE);
    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    gl.disable(gl.BLEND);
  }

  // ---- fireworks ----

  /** The stars of a shell and the pieces of their trails, told once: where they are follows from the time alone. */
  private shell(name: ShellName, seed: number): { shape: WebGLVertexArrayObject; count: number } {
    const key = `${name} ${seed}`;
    const known = this.shells.get(key);
    if (known) return known;
    const { gl } = this;
    for (const [old, { shape, buffer }] of this.shells) {
      if (this.shells.size < 6) break;
      gl.deleteVertexArray(shape);
      gl.deleteBuffer(buffer);
      this.shells.delete(old);
    }
    const spec = SHELLS[name];
    const values: number[] = [];
    // The stars in halves, so that a slower device can leave every other one out.
    const stars = starsOf(spec, seed);
    for (const half of [0, 1]) {
      stars.forEach((star, i) => {
        if (i % 2 !== half) return;
        for (let k = spec.seg - 1; k >= 0; k--) {
          if (k < GLOWING[name]) values.push(star.vx, star.vy, star.burn, star.phase, k, 1);
          values.push(star.vx, star.vy, star.burn, star.phase, k, 0);
        }
      });
    }
    const shape = gl.createVertexArray()!;
    gl.bindVertexArray(shape);
    gl.bindBuffer(gl.ARRAY_BUFFER, this.corners);
    gl.enableVertexAttribArray(0);
    gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
    const buffer = this.buffer(new Float32Array(values));
    for (const [at, size, from] of [
      [1, 4, 0],
      [2, 2, 4],
    ]) {
      gl.enableVertexAttribArray(at);
      gl.vertexAttribPointer(at, size, gl.FLOAT, false, 24, from * 4);
      gl.vertexAttribDivisor(at, 1);
    }
    const made = { shape, buffer, count: values.length / 6 };
    this.shells.set(key, made);
    return made;
  }

  /** Draws the bursts that reach the compartment from [top] on, [high] pixels, added to its wall. */
  private burn(view: View, bursts: SceneBurst[], sharp: number, top: number, high: number): void {
    const { gl } = this;
    gl.enable(gl.BLEND);
    gl.blendFunc(gl.ONE, gl.ONE);
    for (const { shell, seed, x, y, t, still, half } of bursts) {
      const spec = SHELLS[shell];
      if (t < 0 || t > spec.burn) continue;
      if (y + 260 < top || y - 150 > top + high) continue;
      const share = (c: Triple) => c.map((v) => v / 255) as Triple;
      const disc = (dx: number, dy: number, r: number, inner: number[], middle: number[], second: number, outer: number[]) => {
        const { at } = this.haze;
        gl.uniform3f(at.uDisc, x + dx, y + dy, r);
        gl.uniform4fv(at.uInner, inner);
        gl.uniform4fv(at.uMiddle, middle);
        gl.uniform4fv(at.uOuter, outer);
        gl.uniform1f(at.uSecond, second);
        gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
      };
      gl.useProgram(this.haze.program);
      gl.bindVertexArray(this.hazeShape);
      gl.uniform4f(this.haze.at.uView, view.x, view.y, view.width, view.height);
      // Smoke, lit from inside, and in the first moment a flash.
      const smoke = 0.16 * glow(spec, t);
      disc(0, 14 * t, 60 + 26 * t, [...share(mixed(spec.from, spec.to, 0.5)), smoke], [...share(spec.to), smoke * 0.35], 0.6, [...share(spec.to), 0]);
      if (t < 0.22 && !still) {
        const a = 1 - t / 0.22;
        disc(0, 0, 70, [1, 0.98, 0.92, a], [...share(spec.from), 0.5 * a], 0.3, [...share(spec.from), 0]);
      }
      const { shape, count } = this.shell(shell, seed);
      const { at } = this.sparks;
      gl.useProgram(this.sparks.program);
      gl.bindVertexArray(shape);
      gl.uniform4f(at.uView, view.x, view.y, view.width, view.height);
      gl.uniform2f(at.uCentre, x, y);
      gl.uniform1f(at.uT, t);
      gl.uniform4f(at.uShell, spec.drag, spec.fall, spec.burn, 0);
      gl.uniform3f(at.uTrail, spec.tail, spec.seg, spec.width);
      gl.uniform3f(at.uHot, ...share(mixed(spec.from, spec.to, Math.min(1, t / (spec.burn * 0.55)))));
      gl.uniform3f(at.uTo, ...share(spec.to));
      gl.uniform1f(at.uPixel, 1 / sharp);
      gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, half ? Math.ceil(count / 2) : count);
    }
    gl.disable(gl.BLEND);
  }

  /** Gives everything back. */
  end(): void {
    if (!this.lost) this.gl.getExtension("WEBGL_lose_context")?.loseContext();
  }
}

const FACES = "/shelf/timber-faces.webp";
const PANELS = "/shelf/timber-panels.webp";
const FLAME = "/shelf/flame.webp";
/** So high above its place a side is that does not show: far outside the picture. */
const OUT_OF_SIGHT = 1e5;
/** How far each point of the depth of the books is lifted, when their books are pulled out as far as [up] says. */
const liftsOf = ({ count, of }: SceneRoom["depth"], up: ReadonlyMap<number, number>): Float32Array => {
  const lifts = new Float32Array(count * 4);
  of.forEach(({ book, shows }, n) => lifts.fill(up.get(book) ?? (shows ? 0 : OUT_OF_SIGHT), n * 4, n * 4 + 4));
  return lifts;
};
/** The corners of these squares, four points in a strip each, as two triangles. */
const trianglesOf = (squares: number[]): Uint16Array => Uint16Array.from({ length: squares.length * 6 }, (_, i) => squares[Math.floor(i / 6)] * 4 + [0, 1, 2, 2, 1, 3][i % 6]);
const RECTS = new Float32Array(LIGHTS * 4);
const STRENGTHS = new Float32Array(LIGHTS);
