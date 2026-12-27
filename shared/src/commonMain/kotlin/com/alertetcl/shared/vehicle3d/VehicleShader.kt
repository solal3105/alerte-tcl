package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.vehicle3d.ShaderLayout as At

/**
 * Le programme qui peint les véhicules, écrit une seule fois pour les deux téléphones : le même texte se lit en GLSL ES
 * 3.00 (Android) et en Metal (iPhone), où il est enveloppé dans une structure qui porte ses données.
 *
 * Les paupières ont le leur, qui renonce à peindre ce qui dépasse de leur phare ([DrawState.isCut]). Ne jamais écrire de `discard`
 * dans celui du véhicule : la carte graphique devrait alors calculer aussi tout ce qui est caché, et une image coûtait six fois plus.
 */
object VehicleShader {
    /** Les données d'un sommet, dans l'ordre de leurs numéros ; toutes arrivent entre 0 et 1, ou entre -1 et 1. */
    val attributes = listOf(
        Attribute("aPosition", 3, VertexFormat.POSITION, AttributeKind.UNSIGNED_SHORT),
        Attribute("aNormal", 3, VertexFormat.NORMAL, AttributeKind.SIGNED_TEN_BITS),
        Attribute("aLight", 3, VertexFormat.LIGHT, AttributeKind.UNSIGNED_TEN_BITS),
        Attribute("aUv", 2, VertexFormat.UV, AttributeKind.UNSIGNED_SHORT),
        Attribute("aColor", 3, VertexFormat.COLOR, AttributeKind.UNSIGNED_BYTE),
        Attribute("aGlow", 3, VertexFormat.GLOW, AttributeKind.UNSIGNED_BYTE),
        Attribute("aBones", 3, VertexFormat.BONES, AttributeKind.UNSIGNED_BYTE),
        Attribute("aWeights", 3, VertexFormat.WEIGHTS, AttributeKind.UNSIGNED_BYTE),
    )

    enum class AttributeKind { UNSIGNED_SHORT, SIGNED_TEN_BITS, UNSIGNED_TEN_BITS, UNSIGNED_BYTE }

    class Attribute(val name: String, val size: Int, val offset: Int, val kind: AttributeKind)

    /** Les images, dans l'ordre de leurs numéros. */
    val textures = listOf("uLightMap", "uPaint", "uGlass")
    val shadowTextures = listOf("uFrontShadow", "uRearShadow")

    /** Ce que le sommet donne au pixel. Pris au milieu de la part visible du pixel, sauf ceux dont on mesure la pente à l'écran. */
    private val smoothed = listOf("vPosition" to 3, "vRest" to 3, "vSlope" to 3, "vUv" to 2)
    private val centered = listOf("vNormal" to 3, "vRestNormal" to 3, "vLight" to 3, "vColor" to 3, "vGlow" to 3)

    val glslVertex: String
        get() = GLSL_START + frameBlocks + names +
            attributes.mapIndexed { i, a -> "layout(location=$i) in vec${a.size} ${a.name};\n" }.joinToString("") +
            smoothed.joinToString("") { (name, size) -> "out vec$size $name;\n" } +
            centered.joinToString("") { (name, size) -> "centroid out vec$size $name;\n" } +
            VERTEX + "void main(){ gl_Position = placed(); }\n"

    val glslFragment: String get() = glslPixel("color = shaded(gl_FrontFacing, uLook);")

    val glslLidFragment: String get() = glslPixel("color = shaded(gl_FrontFacing, LID); if(isCut()) discard;")

    private fun glslPixel(main: String) = GLSL_START + frameBlocks + names + textures.joinToString("") { "uniform sampler2D $it;\n" } +
        smoothed.joinToString("") { (name, size) -> "in vec$size $name;\n" } +
        centered.joinToString("") { (name, size) -> "centroid in vec$size $name;\n" } +
        GLSL_PIXEL + STUDIO + ATLASES + FRAGMENT + "void main(){ $main }\n"

    val glslShadowVertex: String
        get() = GLSL_START + frameBlocks + names + "layout(location=0) in vec2 aCorner;\nout vec2 vGround;\n" + SHADOW_VERTEX +
            "void main(){ gl_Position = groundCorner(aCorner); }\n"

    val glslShadowFragment: String
        get() = GLSL_START + frameBlocks + names + shadowTextures.joinToString("") { "uniform sampler2D $it;\n" } +
            "in vec2 vGround;\n" + GLSL_PIXEL + SHADOW_FRAGMENT + "void main(){ color = shadow(); }\n"

    val glslFinishVertex: String
        get() = GLSL_START + "layout(location=0) in vec2 aCorner;\nvoid main(){ gl_Position = vec4(aCorner*2.-1., 0., 1.); }\n"

    val glslFinishFragment: String
        get() = GLSL_START + "uniform sampler2D uImage;\n" + GLSL_PIXEL + FINISH +
            "void main(){ color = finished(texelFetch(uImage, ivec2(pixel), 0)); }\n"

    /**
     * Les programmes pour Metal : `vehicleVertex` avec `vehicleFragment` ou `lidFragment`, `shadowVertex` et `shadowFragment`,
     * `finishVertex` et `finishFragment`.
     */
    val metal: String
        get() = METAL_START + names +
            "struct VertexIn {\n" + attributes.mapIndexed { i, a -> "  float${a.size} ${a.name} [[attribute($i)]];\n" }.joinToString("") + "};\n" +
            "struct Varyings {\n  float4 clip [[position]];\n" +
            smoothed.joinToString("") { (name, size) -> "  float$size $name;\n" } +
            centered.joinToString("") { (name, size) -> "  float$size $name [[centroid_perspective]];\n" } + "};\n" +
            "struct VertexStage {\n  constant float4* frame; constant float4* draw;\n" +
            attributes.joinToString("") { "  float${it.size} ${it.name};\n" } + members + VERTEX + "};\n" +
            "vertex Varyings vehicleVertex(VertexIn in [[stage_in]], constant float4* frame [[buffer(1)]], constant float4* draw [[buffer(2)]]) {\n" +
            "  VertexStage s; s.frame = frame; s.draw = draw;\n" +
            attributes.joinToString("") { "  s.${it.name} = in.${it.name};\n" } +
            "  Varyings out; out.clip = s.placed(); out.clip.z = (out.clip.z + out.clip.w)*.5;\n" +
            (smoothed + centered).joinToString("") { (name, _) -> "  out.$name = s.$name;\n" } + "  return out;\n}\n" +
            "struct FragmentStage {\n  constant float4* frame; constant float4* draw; float2 pixel;\n" +
            textures.joinToString("") { "  texture2d<float> $it;\n" } + members + STUDIO + ATLASES + FRAGMENT + "};\n" +
            metalPixel("vehicleFragment", "return s.shaded(isFront, uLook);") +
            metalPixel("lidFragment", "float4 color = s.shaded(isFront, LID); if(s.isCut()) discard_fragment(); return color;") +
            METAL_SHADOW + METAL_FINISH

    private fun metalPixel(name: String, main: String) =
        "fragment float4 $name(Varyings in [[stage_in]], bool isFront [[front_facing]], constant float4* frame [[buffer(1)]], constant float4* draw [[buffer(2)]]" +
            textures.mapIndexed { i, image -> ", texture2d<float> $image [[texture($i)]]" }.joinToString("") + ") {\n" +
            "  FragmentStage s; s.frame = frame; s.draw = draw; s.pixel = in.clip.xy;\n" +
            textures.joinToString("") { "  s.$it = $it;\n" } +
            (smoothed + centered).joinToString("") { (value, _) -> "  s.$value = in.$value;\n" } + "  $main\n}\n"

    private val members = (smoothed + centered).joinToString("") { (name, size) -> "  float$size $name;\n" }

    private val METAL_SHADOW
        get() = "struct GroundVaryings { float4 clip [[position]]; float2 vGround; };\n" +
            "struct GroundVertexStage {\n  constant float4* frame; constant float4* draw; float2 vGround;\n" + SHADOW_VERTEX + "};\n" +
            "vertex GroundVaryings shadowVertex(uint index [[vertex_id]], constant float4* frame [[buffer(1)]], constant float4* draw [[buffer(2)]]) {\n" +
            "  GroundVertexStage s; s.frame = frame; s.draw = draw; GroundVaryings out; out.clip = s.groundCorner(float2(index & 1, index >> 1));\n" +
            "  out.clip.z = (out.clip.z + out.clip.w)*.5; out.vGround = s.vGround; return out;\n}\n" +
            "struct GroundFragmentStage {\n  constant float4* frame; constant float4* draw; float2 pixel; float2 vGround;\n" +
            shadowTextures.joinToString("") { "  texture2d<float> $it;\n" } + SHADOW_FRAGMENT + "};\n" +
            "fragment float4 shadowFragment(GroundVaryings in [[stage_in]], constant float4* frame [[buffer(1)]], constant float4* draw [[buffer(2)]]" +
            shadowTextures.mapIndexed { i, name -> ", texture2d<float> $name [[texture($i)]]" }.joinToString("") + ") {\n" +
            "  GroundFragmentStage s; s.frame = frame; s.draw = draw; s.pixel = in.clip.xy; s.vGround = in.vGround;\n" +
            shadowTextures.joinToString("") { "  s.$it = $it;\n" } + "  return s.shadow();\n}\n"

    private val METAL_FINISH
        get() = "struct FinishStage {\n" + FINISH + "};\n" +
            "vertex float4 finishVertex(uint index [[vertex_id]]) { return float4(float2(index & 1, index >> 1)*2. - 1., 0., 1.); }\n" +
            "fragment float4 finishFragment(float4 at [[position]], texture2d<float> image [[texture(0)]]) { FinishStage s; return s.finished(image.read(uint2(at.xy))); }\n"

    private const val GLSL_START = """#version 300 es
precision highp float; precision highp int;
#define SAMPLE(image, uv) texture(image, uv)
#define SAMPLE_GRAD(image, uv, dx, dy) textureGrad(image, uv, dx, dy)
"""

    private const val GLSL_PIXEL = "#define pixel gl_FragCoord.xy\nout vec4 color;\n"

    private const val METAL_START = """#include <metal_stdlib>
using namespace metal;
constexpr sampler blended(filter::linear, mip_filter::linear, address::clamp_to_edge, max_anisotropy(4));
#define vec2 float2
#define vec3 float3
#define vec4 float4
#define ivec3 int3
#define dFdx dfdx
#define dFdy dfdy
#define atan(y, x) atan2(y, x)
#define SAMPLE(image, uv) image.sample(blended, uv)
#define SAMPLE_GRAD(image, uv, dx, dy) image.sample(blended, uv, gradient2d(dx, dy))
"""

    private val frameBlocks =
        "layout(std140) uniform Frame { vec4 frame[${At.FRAME_SIZE}]; };\nlayout(std140) uniform Draw { vec4 draw[${At.DRAW_SIZE}]; };\n"

    /** Le nom de chaque donnée dans le programme. */
    private val names = Look.entries.joinToString("") { "#define ${it.name} ${it.ordinal}\n" } + """
#define uEye frame[${At.EYE_NIGHT}].xyz
#define uNight frame[${At.EYE_NIGHT}].w
#define uLow frame[${At.BOX}].xyz
#define uExtent frame[${At.BOX}].w
#define uScreen frame[${At.SCREEN}].xy
#define uMargin frame[${At.SCREEN}].z
#define uEdge frame[${At.SCREEN}].w
#define uFlex frame[${At.FLEX_LIDS}].xy
#define uLidRadii frame[${At.FLEX_LIDS}].zw
#define uGround frame[${At.GROUND_LAMP}].xyz
#define uLampRadius frame[${At.GROUND_LAMP}].w
#define uFrontEnd frame[${At.CAR}].x
#define uRearEnd frame[${At.CAR}].y
#define uFloor frame[${At.CAR}].z
#define uBodyLine frame[${At.CAR}].w
#define uLightMapSize frame[${At.ATLASES}].xy
#define uPaintSize frame[${At.ATLASES}].zw
#define uDisplay frame[${At.DISPLAY}]
#define uColumns frame[${At.DOTS}].x
#define uLook int(draw[${At.LOOK}].x + .5)
#define uCar int(draw[${At.LOOK}].y + .5)
#define uFixedLight draw[${At.LOOK}].z
#define uIsLive (draw[${At.LOOK}].w > .5)
#define uRough draw[${At.VARNISH}].x
#define uFacing draw[${At.VARNISH}].y
#define uCoat draw[${At.VARNISH}].z
#define uCoatRough draw[${At.VARNISH}].w
#define uMetal draw[${At.SUBSTANCE}].x
#define uEmission draw[${At.SUBSTANCE}].y
#define uInset draw[${At.SUBSTANCE}].z
#define uLamp draw[${At.SUBSTANCE}].w
#define uTint draw[${At.TINT}].xyz
#define uLightScale draw[${At.TINT}].w
#define uDay draw[${At.DAY}].xyz
#define uIsRigid (draw[${At.DAY}].w > .5)
#define uIsFar (draw[${At.DAY}].w > 1.5)
#define uLidPlane draw[${At.LID_PLANE}]
#define uLidOpening draw[${At.LID_OPENING}].x
#define NIGHT vec3(.30, .345, .49)
"""

    /** Le sommet : porté par ses os, il ploie avec tout le véhicule. Une paupière se courbe ici, d'après son ouverture. */
    private val VERTEX = """
vec4 onScreen(vec3 at){ vec4 q = vec4(at, 1.); return vec4(dot(frame[${At.VIEW}], q), dot(frame[${At.VIEW + 1}], q), dot(frame[${At.VIEW + 2}], q), dot(frame[${At.VIEW + 3}], q)); }
vec4 placed(){
  vec3 p = uLow + aPosition*uExtent, n = aNormal;
  if(uLook == LID){
    float a = uLidOpening*aPosition.x, b = a + aPosition.y*3.14159265, turn = aPosition.z*6.2831853;
    vec2 d = vec2(sin(b), cos(b)), r = vec2(sin(a), cos(a))*(uLidRadii.x + uLidRadii.y)*.5 + d*(uLidRadii.x - uLidRadii.y)*.5;
    p = vec3(r.x*cos(turn), r.x*sin(turn), r.y); n = vec3(d.x*cos(turn), d.x*sin(turn), d.y);
  }
  vec4 x = draw[${At.RIGID}], y = draw[${At.RIGID + 1}], z = draw[${At.RIGID + 2}];
  if(!uIsRigid){
    ivec3 b = ivec3(aBones*255. + .5)*3 + ${At.BONES}; vec3 w = aWeights;
    x = frame[b.x]*w.x; y = frame[b.x+1]*w.x; z = frame[b.x+2]*w.x;
    if(w.y > 0.){ x += frame[b.y]*w.y; y += frame[b.y+1]*w.y; z += frame[b.y+2]*w.y; }
    if(w.z > 0.){ x += frame[b.z]*w.z; y += frame[b.z+1]*w.z; z += frame[b.z+2]*w.z; }
  }
  vec4 q = vec4(p, 1.); vec3 at = vec3(dot(x, q), dot(y, q), dot(z, q));
  vec3 cx = cross(y.xyz, z.xyz), cy = cross(z.xyz, x.xyz), cz = cross(x.xyz, y.xyz);
  vec3 m = vec3(dot(cx, n), dot(cy, n), dot(cz, n))/dot(x.xyz, cx);
  float t = max(at.z - .12, 0.)/1.15; at.xy += uFlex*t*t; m.z -= dot(uFlex, m.xy)*2.*t/1.15;
  if(uInset > 0. && abs(p.x) > .42){
    vec3 side = normalize(vec3(x.x, y.x, z.x))*sign(p.x); float hidden = clamp((dot(side, normalize(uEye - at)) + .05)/.07, 0., 1.);
    at -= side*uInset*(1. - hidden*hidden*(3. - 2.*hidden));
  }
  vPosition = at; vRest = p; vNormal = m; vSlope = m; vRestNormal = n;
  vLight = uFixedLight > 0. ? vec3(uFixedLight) : aLight*aLight*uLightScale;
  vColor = aColor; vGlow = aGlow; vUv = aUv*2. - .5;
  vec4 clip = onScreen(at); if(uIsFar) clip.z = clip.w;
  return clip;
}
"""

    /** Un panneau de lumière du studio qui se reflète : sa direction, ses demi-côtés, sa force et son flou. */
    private class Panel(direction: Vec3, val width: Double, val height: Double, val strength: Double, val blur: Double) {
        val toward = direction.normalized()
        val across = Vec3(0.0, 0.0, 1.0).cross(toward).normalized()
        val up = toward.cross(across)

        fun over(under: String, blur: String) =
            "panel($under, d, ${toward.glsl}, ${across.glsl}, ${up.glsl}, vec4($width, $height, $strength, ${this.blur}), $blur)"
    }

    private val Vec3.glsl get() = "vec3($x, $y, $z)"

    private val window = Panel(Vec3(0.95, -1.00, 0.80), 0.085, 0.115, 16.0, 0.02)
    private val panels = listOf(
        Panel(Vec3(0.25, -0.30, 1.0), 0.75, 0.42, 2.6, 0.03) to "s + soft",
        window to "s + .22*soft",
        Panel(Vec3(-1.0, 0.95, 0.42), 0.16, 0.62, 1.1, 0.10) to "s",
        Panel(Vec3(-1.0, 0.45, 0.36), 0.05, 0.55, 0.8, 0.06) to "s",
        Panel(Vec3(1.0, 1.10, 0.42), 0.16, 0.62, 1.1, 0.10) to "s",
        Panel(Vec3(-1.0, -0.55, 0.62), 0.22, 0.24, 1.2, 0.10) to "s"
    )

    /** Ce qui se reflète dans la peinture, les vitres et les phares. Sur la grande carrosserie, le plafonnier s'y fond ([soft]). */
    private val STUDIO = """
float ramp(float from, float to, float x){ float t = clamp((x - from)/(to - from), 0., 1.); return t*t*(3. - 2.*t); }
float slope(float x){ return ramp(0., 1., x); }
vec3 panel(vec3 under, vec3 d, vec3 toward, vec3 across, vec3 up, vec4 shape, float blur){
  float c = dot(d, toward); if(c < .05) return under;
  float x = dot(d, across)/c, y = dot(d, up)/c, f = shape.w + blur;
  if(abs(x) > shape.x + .5*f || abs(y) > shape.y + .5*f) return under;
  float mx = slope((shape.x - abs(x))/f + .5) - slope((-shape.x - abs(x))/f + .5), my = slope((shape.y - abs(y))/f + .5) - slope((-shape.y - abs(y))/f + .5);
  mx = max(mx - max(0., 1. - slope((shape.x + abs(x))/f + .5)), 0.); my = max(my - max(0., 1. - slope((shape.y + abs(y))/f + .5)), 0.);
  return mix(under, vec3(shape.z), mx*my);
}
vec3 studio(vec3 d, float r, float soft){
  float h = d.z, s = 2.6*r*r + .35*r;
  float e = h < -.05 ? mix(.04, .06, (h + 1.)/.95) : h < .02 ? mix(.06, .09, (h + .05)/.07) : h < .35 ? mix(.09, .14, (h - .02)/.33) : mix(.14, .32, (h - .35)/.65);
  vec3 seen = e*vec3(.96, .98, 1.03);
${panels.joinToString("\n") { (panel, blur) -> "  seen = ${panel.over("seen", blur)};" }}
  return seen;
}
vec3 headlightSky(vec3 d){
  vec3 sky = vec3(.96, .98, 1.03)*(.07 + 2.3*pow(clamp(dot(d, ${Vec3(-0.42, -0.16, 0.90).normalized().glsl})*.5 + .5, 0., 1.), 9.));
  return ${window.over("sky", ".012")};
}
"""

    /** La lumière et la peinture de la carrosserie, lues dans leurs planches : une image par côté de chaque voiture. */
    private val ATLASES = """
vec4 smoothLight(vec2 p, vec2 last, vec2 origin){
  p = clamp(p, vec2(0.), last) + origin + .5; vec2 f = fract(p - .5), i = p - .5 - f;
  vec2 w0 = (1. - f)*(1. - f)*(1. - f)/6., w1 = (4. - 6.*f*f + 3.*f*f*f)/6., w3 = f*f*f/6., w2 = 1. - w0 - w1 - w3;
  vec2 g0 = w0 + w1, g1 = w2 + w3, h0 = (i - .5 + w1/g0)/uLightMapSize, h1 = (i + 1.5 + w3/g1)/uLightMapSize;
  return vec4((SAMPLE(uLightMap, h0).rgb*g0.x + SAMPLE(uLightMap, vec2(h1.x, h0.y)).rgb*g1.x)*g0.y + (SAMPLE(uLightMap, vec2(h0.x, h1.y)).rgb*g0.x + SAMPLE(uLightMap, h1).rgb*g1.x)*g1.y, 1.);
}
vec4 lightOn(int side, vec2 p){
  vec4 place = frame[${At.LIGHT_SIDES} + 2*side]; if(place.y <= 0.) return vec4(0.);
  return smoothLight((p - frame[${At.LIGHT_SIDES + 1} + 2*side].xy)/place.w, place.yz - 1., vec2(2., place.x));
}
vec3 skinLight(int car, vec3 p, vec3 n, vec3 otherwise){
  vec3 a = max(abs(n) - .12, vec3(0.)); a = a*a*a; int first = car == 2 ? 5 : 0; vec4 s = vec4(otherwise, 1.)*(.002 + 3.*max(-n.z - .25, 0.));
  if(a.x > 0.) s += a.x*lightOn(first + (n.x < 0. ? 0 : 1), p.yz);
  if(n.z > .12) s += a.z*lightOn(first + 2, p.xy);
  if(a.y > 0.) s += a.y*lightOn(first + (n.y < 0. ? 3 : 4), p.xz);
  return s.rgb/s.a;
}
vec4 paintOn(int side, vec2 p, vec2 dx, vec2 dy){
  vec4 r = frame[${At.PAINT_SIDES} + 2*side], o = frame[${At.PAINT_SIDES + 1} + 2*side]; if(r.z <= 0.) return vec4(.945, .945, .955, 1.);
  vec2 q = clamp(vec2(p.x - o.x, o.y - p.y)*o.z, vec2(1.), r.zw - 1.), k = vec2(o.z, -o.z)/uPaintSize;
  return vec4(SAMPLE_GRAD(uPaint, (q + r.xy)/uPaintSize, dx*k, dy*k).rgb, 1.);
}
vec3 painted(int car, vec3 p, vec3 n){
  vec3 dx = dFdx(p), dy = dFdy(p), a = abs(n); a = pow(a/max(a.x, max(a.y, a.z)), vec3(14.)); a.z *= ramp(-.10, .10, vNormal.z);
  int first = car == 2 ? 5 : 0; vec4 s = vec4(0.);
  if(a.x > .002) s += a.x*paintOn(first + (n.x < 0. ? 0 : 1), p.yz, dx.yz, dy.yz);
  if(a.y > .002) s += a.y*paintOn(first + (n.y < 0. ? 3 : 4), p.xz, dx.xz, dy.xz);
  if(a.z > .002) s += a.z*paintOn(first + 2, p.xy, dx.xy, dy.xy);
  return s.a > 0. ? s.rgb/s.a : vec3(.945, .945, .955);
}
"""

    private val AMBIENT = listOf("", "*n.x", "*n.y", "*n.z", "*(n.x*n.y)", "*(n.y*n.z)", "*(3.*n.z*n.z - 1.)", "*(n.x*n.z)", "*(n.x*n.x - n.y*n.y)")
        .withIndex().joinToString(" + ") { (i, term) -> "frame[${At.HARMONICS + i}].xyz$term" }

    /** Le pixel d'une pièce peinte à la façon de [Look]. */
    private val FRAGMENT = """
vec3 toLinear(vec3 c){ return mix(c/12.92, pow((c + .055)/1.055, vec3(2.4)), step(vec3(.04045), c)); }
vec3 ambient(vec3 n){ return max($AMBIENT, vec3(.02)); }
vec3 between(float r, float a, float b, vec3 x, vec3 y){ return mix(x, y, clamp((r - a)/(b - a), 0., 1.)); }
float band(float x, float a, float b, float f){ return ramp(a - f, a + f, x)*(1. - ramp(b - f, b + f, x)); }
float groove(float u, float width){ float w = max(width, fwidth(u)*1.1), t = clamp(1. - (u/w)*(u/w), 0., 1.); return pow(t, 1.2)*width/w; }
float litDot(vec2 uv){
  vec2 p = (uv - uDisplay.xy)*uDisplay.zw, c = floor(p); float w = fwidth(p.x);
  if(c.x < 0. || c.x >= uColumns || c.y < 0. || c.y > 6.) return 0.;
  // En nombres entiers : une carte graphique ne calcule pas juste les puissances de deux
  int column = int(c.x), three = column/3, dots = int(frame[${At.TEXT} + three/4][three - three/4*4]);
  int isLit = (dots >> ((column - three*3)*7 + int(c.y))) & 1;
  return float(isLit)*mix(clamp((.43 - length(p - c - .5))/w + .5, 0., 1.), .58, ramp(.5, 1.2, w));
}
bool isCut(){ return dot(uLidPlane.xyz, vPosition) > uLidPlane.w; }
vec4 shaded(bool isFront, int look){
  int car = uCar;
  vec3 N = normalize(vNormal), Nr = normalize(vRestNormal), V = normalize(uEye - vPosition);
  if(look == WHEEL && !isFront){ N = -N; Nr = -Nr; }
  float rough = uRough, facing = .0674*uFacing, coat = uCoat, coatRough = uCoatRough, metal = uMetal, emission = uEmission, soft = look == BODY || look == LID ? .30 : 0.;
  vec3 A = toLinear(vColor)*uTint, M = toLinear(vGlow); float inside = clamp(max(vGlow.r, max(vGlow.g, vGlow.b))*12., 0., 1.);
  float under = look == BODY || look == UNDERSIDE ? ramp(-.55, -.85, Nr.z)*step(vRest.z, uFloor) : 0.;
  if(look == BODY && uPaintSize.x > 0.){ vec2 q = vUv*2. - 1.; A *= mix(toLinear(painted(car, vRest, vec3(q, sqrt(max(0., 1. - dot(q, q)))))), vec3(.012, .018, .03), inside); }
  A = mix(A, vec3(.030, .047, .085), under);
  float end = look == BODY ? clamp(1. - (car == 1 ? uFrontEnd - vRest.y : vRest.y - uRearEnd)/.029, 0., 1.)*(1. - inside) : 0.;
  vec3 L = car > 0 ? mix(skinLight(car, vRest, Nr, vLight)*(1. - .80*ramp(.50, .96, end)), vLight, inside) : vLight;
  A = mix(A, vec3(.030, .047, .085), ramp(.80, .97, end));
  vec3 face = Nr; if(look == LIP){ face = normalize(vLight*2. - 1.); L = skinLight(1, vRest, face, vec3(.6)); }
  vec3 E = uIsLive ? ambient(N)*vLight : L*(ambient(N) + .05)/(ambient(face) + .05);
  float cabin = car > 0 ? clamp(max(M.r, max(M.g, M.b))*12., 0., 1.) : 0.; E = mix(E, vec3(.21, .38, .61), cabin*.85);
  E *= 1. - .36*coat;
  float open = uIsLive ? 1. : clamp(dot(L, vec3(.33))/dot(ambient(Nr), vec3(.33)), 0., 1.);
  if(uBodyLine > 0. && (look == BODY || look == UNDERSIDE)){
    float y = vRest.y, H = 0.;
    if(look == BODY){
      float along = (y < .8 ? slope((y + .42)/.09) : 0.) + (y > .9 ? 1. - slope((y - 2.)/.1) : 0.), u = vRest.z - uBodyLine; H = along*groove(u, .0050);
      N = normalize(N + vec3(0., 0., H*clamp(u/.004, -1., 1.)*.30));
    } else {
      H = max(max(max(groove(y + .330, .0040), groove(y - .125, .0040)), max(groove(y - .675, .0040), groove(y - 1.050, .0040))), max(groove(y - 1.580, .0040), groove(y - 2.050, .0040)));
    }
    A *= 1. - .55*H; open *= 1. - .5*H;
  } else if(look == HEADLIGHT){
    float r = length(vRest.xz)/max(uLamp, .02); vec3 rim = toLinear(vec3(.208, .278, .365)), a = toLinear(vec3(.373, .290, .188)), b = toLinear(vec3(.184, .204, .220));
    A = mix(rim, r < .056 ? between(r, .048, .056, toLinear(vec3(.541, .373, .165)), a) : r < .070 ? between(r, .056, .070, a, b) : between(r, .070, .084, b, rim), min(uLamp, 1.));
  } else if(look == LAMP){
    float r = length(vRest.xz)/uLampRadius;
    vec3 c1 = toLinear(vec3(1., .973, .706)), c2 = toLinear(vec3(.992, .922, .565)), c3 = toLinear(vec3(1., .961, .651)), c4 = toLinear(vec3(1., .933, .565)), c5 = toLinear(vec3(.980, .871, .463)), c6 = toLinear(vec3(1., .922, .533)), c7 = toLinear(vec3(1., .875, .424)), c8 = toLinear(vec3(.902, .710, .267));
    A = r < .34 ? between(r, 0., .34, toLinear(vec3(1., .992, .839)), c1) : r < .38 ? between(r, .34, .38, c1, c2) : r < .42 ? between(r, .38, .42, c2, c3) : r < .62 ? between(r, .42, .62, c3, c4) : r < .66 ? between(r, .62, .66, c4, c5) : r < .70 ? between(r, .66, .70, c5, c6) : r < .88 ? between(r, .70, .88, c6, c7) : r < .94 ? between(r, .88, .94, c7, c8) : between(r, .94, 1., c8, toLinear(vec3(.769, .541, .173)));
    float flute = .5 + .5*cos(atan(vRest.z, vRest.x)*28.), crisp = 1. - ramp(.25, .7, fwidth(r)*18.);
    A *= 1. + crisp*(.16*(flute - .55)*ramp(.40, .58, r)*(1. - ramp(.84, .92, r)) - .10*band(r, .375, .405, .012));
  }
  float nv = clamp(dot(N, V), 0., 1.); vec3 R = reflect(-V, N);
  vec3 S = normalize(vSlope), sx = dFdx(S), sy = dFdy(S); float spread = min(.55*(dot(sx, sx) + dot(sy, sy)), .30); rough = sqrt(rough*rough + spread); coatRough = sqrt(coatRough*coatRough + spread);
  float fresnel = pow(1. - min(1., nv + fwidth(nv)), 5.); if(look == HEADLIGHT) fresnel *= ramp(.10, .55, nv);
  E *= mix(vec3(1.), NIGHT, uNight);
  float below = max(.35 - N.z, 0.)/1.35; E += uGround*below*below*(look == LID ? .30 : 1.) + uDay*(.55 - .45*N.z);
  if(look == LID) E += vec3(1., .62, .22)*.42*uNight*uLamp;
  if(uNight > 0. && (car == 1 || look == LIP)) for(int i = 0; i < 2; i++){ vec4 glow = frame[${At.GLOWS} + i]; vec3 q = vRest - glow.xyz; float d = dot(q, q); E += vec3(1., .62, .22)*glow.w*uNight*(.62*exp(-d*26.) + .20*exp(-d*5.)); }
  if(look == GLASS){
    if(!isFront) return vec4(mix(vec3(.235, .42, .635), vec3(.030, .045, .085), uNight), 1.);
    vec2 uv = vec2(vUv.x, clamp(1. - vUv.y, .004, .996)); float lit = uFacing < .5 ? litDot(uv) : 0.;
    vec3 c = mix(toLinear(SAMPLE(uGlass, vec2(uv.x, uv.y*.5)).rgb), vec3(1., .434, .0212), lit); float a = max(SAMPLE(uGlass, vec2(uv.x, uv.y*.5 + .5)).r, lit);
    float f = (.04 + .96*fresnel)*uFacing; if(uFacing < .5){ float h = min(R.z, .33); R = vec3(normalize(R.xy + vec2(0., -.02))*sqrt(1. - h*h), h); }
    vec3 s = studio(R, .02, 0.)*mix(1., .55, uNight), over = mix(c*(.38*E + .26*(1. - .75*uNight)), c*(1.15 + .6*uNight), lit);
    a *= 1. - .52*uNight*(1. - ramp(.85, .95, a));
    return vec4(over*a*(1. - f) + s*f, a*(1. - f) + f);
  }
  float reflects = mix(1., ramp(.05, .85, open), .85)*(1. - cabin)*(1. - .9*under)*(1. - ramp(.25, .85, end));
  vec3 F0 = mix(vec3(facing), A, metal), F = F0 + (max(vec3(1. - rough), F0) - F0)*fresnel;
  float evening = mix(1., .55, uNight); vec3 warm = mix(vec3(1.), vec3(1.85, 1.12, .42), uNight);
  if(look == LAMP) warm = vec3(1. + .5*uNight); else if(emission < .4) warm = vec3(1. - .4*uNight);
  if(uNight > 0.){ float m = dot(M, vec3(.25, .45, .30)); M = mix(M, m*mix(vec3(6.4, 3.3, 1.05), vec3(6.6, 4.6, 2.1), ramp(.05, .16, m)), uNight); }
  if(look == INTERIOR){ emission *= .66 + .58*ramp(-.35, .95, dot(N, vec3(-.35, -.62, .70))); E = .45*dot(E, vec3(.3, .5, .2))*vec3(.80, .97, 1.20); }
  vec3 C = A*(1. - metal)*(E*(1. - facing) + emission*warm) + M;
  if(look == INTERIOR) C += mix(vec3(.75, .85, 1.), A, .4)*(uEmission > .8 ? .55 : .10)*pow(max(dot(N, normalize(V + vec3(-.35, -.62, .70))), 0.), uEmission > .8 ? 38. : 14.)*(1. - .5*uNight);
  C += F*studio(R, rough, soft)*reflects*mix(1., 1.25, metal)*evening;
  float varnish = coat*(1. - cabin)*(1. - ramp(.25, .85, end))*(.04 + .96*fresnel);
  C = C*(1. - varnish) + varnish*(look == HEADLIGHT ? headlightSky(R) : studio(R, coatRough, soft))*reflects*evening;
  if(look == BODY) C *= 1. - uEdge*ramp(.55, 1., 1. - nv);
  return vec4(C, 1.);
}
"""

    private val SHADOW_VERTEX = """
vec4 groundCorner(vec2 corner){
  vGround = vec2(${At.GROUND[0]}, ${At.GROUND[1]}) + corner*vec2(${At.GROUND[2]}, ${At.GROUND[3]});
  vec4 q = vec4(vGround, 0., 1.); return vec4(dot(frame[${At.VIEW}], q), dot(frame[${At.VIEW + 1}], q), dot(frame[${At.VIEW + 2}], q), dot(frame[${At.VIEW + 3}], q));
}
"""

    /** Le sol : l'ombre de chaque voiture et du repère, plus douces quand ils s'éloignent du sol, et la nuit ce que les phares éclairent. */
    private val SHADOW_FRAGMENT = """
float ramp(float from, float to, float x){ float t = clamp((x - from)/(to - from), 0., 1.); return t*t*(3. - 2.*t); }
vec2 spot(vec2 p, vec2 turn, vec4 box){ return (vec2(turn.x*p.x + turn.y*p.y, turn.x*p.y - turn.y*p.x) - box.xy)/box.zw; }
float darkness(vec3 dark, vec2 u, float height){
  vec2 b = min(u, 1. - u); vec3 t = max(dark - .010, vec3(0.))*ramp(0., .20, min(b.x, b.y));
  return height < .12 ? mix(t.r, t.g, height/.12) : mix(t.g, t.b, clamp((height - .12)/.23, 0., 1.))*(1. - clamp((height - .35)/1.2, 0., .8));
}
vec4 shadow(){
  vec4 turns = draw[${At.SHADOW_TURNS}], frontMove = draw[${At.SHADOW_MOVES}], rearMove = draw[${At.SHADOW_MOVES + 1}], rearBox = draw[${At.SHADOW_BOXES + 1}], last = draw[${At.SHADOW}];
  vec2 u = spot(vGround - frontMove.xy, turns.xy, draw[${At.SHADOW_BOXES}]);
  float light = 1. - darkness(SAMPLE(uFrontShadow, vec2(u.x, 1. - u.y)).rgb, u, frontMove.z);
  if(rearBox.z > 0.){ u = spot(vGround - rearMove.xy, turns.zw, rearBox); light *= 1. - darkness(SAMPLE(uRearShadow, vec2(u.x, 1. - u.y)).rgb, u, rearMove.z); }
  float a = (1. - light)*last.w; vec4 lit = vec4(0.);
  for(int i = 0; i < 2; i++){
    vec4 beam = draw[${At.BEAMS} + i]; vec2 q = vGround - beam.xy; q = vec2(last.x*q.x + last.y*q.y, last.x*q.y - last.y*q.x);
    float d = -q.y, w = .13 + .36*max(d, 0.); lit = max(lit, vec4(1., .80, .44, 1.)*exp(-q.x*q.x/(w*w))*ramp(.02, .40, d)*exp(-max(d, 0.)*.95)*beam.w);
  }
  lit *= ramp(${At.GROUND[1]}, ${At.GROUND[1] + 2}, vGround.y);
  vec2 e = pixel/uScreen; e = min(e, 1. - e); float border = uMargin > 0. ? ramp(0., uMargin, e.x)*ramp(0., uMargin, e.y) : 1.;
  return (vec4(0., 0., 0., a) + lit*(1. - a))*border;
}
"""

    /** De l'image de travail à l'écran : une couleur à moitié transparente s'y range autrement. */
    private const val FINISH = """
vec4 finished(vec4 c){ vec3 l = c.a > 0. ? clamp(c.rgb/c.a, 0., 1.) : vec3(0.); return vec4(mix(l*12.92, 1.055*pow(l, vec3(1./2.4)) - .055, step(vec3(.0031308), l))*c.a, c.a); }
"""
}
