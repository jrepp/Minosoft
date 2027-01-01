/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.system.opengl.probe

internal object OpenGlProbeShaders {
    val fullscreen = """
        #version 330 core
        void main() {
            vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
            gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
        }
    """.trimIndent()
    private val outputs = """
        layout(location=0) out vec4 identityDistance;
        layout(location=1) out vec4 surfaceNormal;
        layout(location=2) out vec4 diagnosticColor;
        uniform int objectId;
        uniform int materialId;
        void outputHit(float distance, vec3 normal) {
            identityDistance = vec4(float(objectId), float(materialId), distance, 1.0);
            surfaceNormal = vec4(normalize(normal), 1.0);
            diagnosticColor = vec4(fract(vec3(objectId) * vec3(0.31, 0.57, 0.79)), 1.0);
        }
    """.trimIndent()
    val rayFragment = """
        #version 330 core
        uniform samplerBuffer geometry;
        uniform samplerBuffer nodes;
        uniform samplerBuffer rays;
        uniform vec3 translation;
        uniform int domain;
        uniform int nodeCount;
        ${outputs}
        bool boxHit(vec3 lo, vec3 hi, vec3 origin, vec3 direction, float nearT, float farT) {
            float low = nearT;
            float high = farT;
            for (int axis=0; axis<3; axis++) {
                if (direction[axis] == 0.0) {
                    if (origin[axis] < lo[axis] || origin[axis] > hi[axis]) return false;
                } else {
                    float a = (lo[axis] - origin[axis]) / direction[axis];
                    float b = (hi[axis] - origin[axis]) / direction[axis];
                    low = max(low, min(a,b)); high = min(high, max(a,b));
                    if (low > high) return false;
                }
            }
            return true;
        }
        void main() {
            int ray = int(gl_FragCoord.x);
            vec4 o = texelFetch(rays, ray * 3);
            vec4 d = texelFetch(rays, ray * 3 + 1);
            if (int(texelFetch(rays, ray * 3 + 2).x) != domain) discard;
            vec3 origin = o.xyz - translation;
            float nearest = d.w;
            bool found = false;
            vec3 normal = vec3(0.0);
            int stack[32]; int size = 1; stack[0] = 0;
            // A balanced tree has depth <= 16. Every node is visited at most once.
            for (int visit=0; visit<nodeCount && size>0; visit++) {
                int node = stack[--size];
                vec4 lo = texelFetch(nodes, node * 2);
                vec4 hi = texelFetch(nodes, node * 2 + 1);
                if (!boxHit(lo.xyz, hi.xyz, origin, d.xyz, o.w, nearest)) continue;
                if (lo.w >= 0.0) {
                    stack[size++] = int(hi.w); stack[size++] = int(lo.w);
                    continue;
                }
                int first = -int(lo.w) - 1;
                for (int index=0; index<int(hi.w); index++) {
                    int triangle = (first + index) * 3;
                    vec3 a = texelFetch(geometry, triangle).xyz;
                    vec3 edge1 = texelFetch(geometry, triangle+1).xyz - a;
                    vec3 edge2 = texelFetch(geometry, triangle+2).xyz - a;
                    vec3 p = cross(d.xyz, edge2);
                    float determinant = dot(edge1, p);
                    if (abs(determinant) < 1e-8) continue;
                    vec3 t = origin - a;
                    float u = dot(t,p) / determinant;
                    if (u < -1e-6 || u > 1.0 + 1e-6) continue;
                    vec3 q = cross(t, edge1);
                    float v = dot(d.xyz,q) / determinant;
                    if (v < -1e-6 || u + v > 1.0 + 1e-6) continue;
                    float distance = dot(edge2,q) / determinant;
                    if (distance < o.w || distance > nearest) continue;
                    nearest = distance; normal = cross(edge1, edge2); found = true;
                }
            }
            if (!found) discard;
            gl_FragDepth = min(nearest / d.w, 0.99999994);
            outputHit(nearest, normal);
        }
    """.trimIndent()
    val rasterVertex = """
        #version 330 core
        uniform samplerBuffer geometry;
        uniform mat4 viewProjection;
        uniform vec3 translation;
        out vec3 position;
        flat out vec3 normal;
        void main() {
            position = texelFetch(geometry, gl_VertexID).xyz + translation;
            int first = (gl_VertexID / 3) * 3;
            vec3 a = texelFetch(geometry, first).xyz;
            normal = cross(texelFetch(geometry, first+1).xyz-a, texelFetch(geometry, first+2).xyz-a);
            gl_Position = viewProjection * vec4(position, 1.0);
        }
    """.trimIndent()
    val rasterFragment = """
        #version 330 core
        in vec3 position;
        flat in vec3 normal;
        uniform vec3 eye;
        uniform float depthOffset;
        ${outputs}
        void main() {
            gl_FragDepth = clamp(gl_FragCoord.z + depthOffset, 0.0, 1.0);
            outputHit(length(position-eye), normal);
        }
    """.trimIndent()
}
