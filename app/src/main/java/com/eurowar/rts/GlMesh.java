package com.eurowar.rts;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Procedural 3D triangle mesh builder with GPU VBO upload for OpenGL ES 2.0.
 * Vertex format: [x, y, z, nx, ny, nz, r, g, b] (9 floats = 36 bytes stride).
 */
public class GlMesh {
    public static final int FLOATS_PER_VERTEX = 9;
    public static final int STRIDE_BYTES = FLOATS_PER_VERTEX * 4;

    private float[] data;
    private int floatCount = 0;
    private int vertexCount = 0;

    private int vboId = 0;
    private FloatBuffer cpuBuffer;
    private boolean finalized = false;

    public GlMesh(int initialVertexCapacity) {
        this.data = new float[Math.max(64, initialVertexCapacity) * FLOATS_PER_VERTEX];
    }

    public int getVertexCount() {
        return vertexCount;
    }

    private void ensureCapacity(int extraVertices) {
        int neededFloats = floatCount + extraVertices * FLOATS_PER_VERTEX;
        if (neededFloats > data.length) {
            int newCap = Math.max(neededFloats, data.length * 2);
            float[] next = new float[newCap];
            System.arraycopy(data, 0, next, 0, floatCount);
            data = next;
        }
    }

    public void addVertex(float x, float y, float z, float nx, float ny, float nz,
                          float r, float g, float b) {
        ensureCapacity(1);
        int i = floatCount;
        data[i] = x;
        data[i + 1] = y;
        data[i + 2] = z;
        data[i + 3] = nx;
        data[i + 4] = ny;
        data[i + 5] = nz;
        data[i + 6] = r;
        data[i + 7] = g;
        data[i + 8] = b;
        floatCount += FLOATS_PER_VERTEX;
        vertexCount++;
    }

    public static float red(int argb) {
        return ((argb >> 16) & 0xFF) / 255f;
    }

    public static float green(int argb) {
        return ((argb >> 8) & 0xFF) / 255f;
    }

    public static float blue(int argb) {
        return (argb & 0xFF) / 255f;
    }

    public void addTri(float x1, float y1, float z1,
                       float x2, float y2, float z2,
                       float x3, float y3, float z3, int argb) {
        float ux = x2 - x1, uy = y2 - y1, uz = z2 - z1;
        float vx = x3 - x1, vy = y3 - y1, vz = z3 - z1;
        float nx = uy * vz - uz * vy;
        float ny = uz * vx - ux * vz;
        float nz = ux * vy - uy * vx;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 1e-6f) {
            nx /= len;
            ny /= len;
            nz /= len;
        } else {
            nx = 0f;
            ny = 1f;
            nz = 0f;
        }
        float r = red(argb), g = green(argb), b = blue(argb);
        addVertex(x1, y1, z1, nx, ny, nz, r, g, b);
        addVertex(x2, y2, z2, nx, ny, nz, r, g, b);
        addVertex(x3, y3, z3, nx, ny, nz, r, g, b);
    }

    public void addQuad(float x1, float y1, float z1,
                        float x2, float y2, float z2,
                        float x3, float y3, float z3,
                        float x4, float y4, float z4, int argb) {
        addTri(x1, y1, z1, x2, y2, z2, x3, y3, z3, argb);
        addTri(x1, y1, z1, x3, y3, z3, x4, y4, z4, argb);
    }

    public void addBox(float cx, float cy, float cz, float sx, float sy, float sz, int argb) {
        addBoxTransformed(cx, cy, cz, sx, sy, sz, 0f, 0f, argb);
    }

    public void addBoxRotY(float cx, float cy, float cz, float sx, float sy, float sz,
                           float yawRad, int argb) {
        addBoxTransformed(cx, cy, cz, sx, sy, sz, yawRad, 0f, argb);
    }

    public void addBoxRotZ(float cx, float cy, float cz, float sx, float sy, float sz,
                           float pitchRad, int argb) {
        addBoxTransformed(cx, cy, cz, sx, sy, sz, 0f, pitchRad, argb);
    }

    private void addBoxTransformed(float cx, float cy, float cz, float sx, float sy, float sz,
                                   float yawRad, float pitchRad, int argb) {
        float hx = sx * 0.5f;
        float hy = sy * 0.5f;
        float hz = sz * 0.5f;

        float cosP = (float) Math.cos(pitchRad);
        float sinP = (float) Math.sin(pitchRad);
        float cosY = (float) Math.cos(yawRad);
        float sinY = (float) Math.sin(yawRad);

        float[][] local = {
            {-hx, -hy,  hz}, { hx, -hy,  hz}, { hx,  hy,  hz}, {-hx,  hy,  hz}, // +Z front
            { hx, -hy, -hz}, {-hx, -hy, -hz}, {-hx,  hy, -hz}, { hx,  hy, -hz}  // -Z back
        };
        float[][] p = new float[8][3];
        for (int i = 0; i < 8; i++) {
            float lx = local[i][0];
            float ly = local[i][1];
            float lz = local[i][2];
            // Pitch around Z
            float px1 = lx * cosP - ly * sinP;
            float py1 = lx * sinP + ly * cosP;
            float pz1 = lz;
            // Yaw around Y
            p[i][0] = cx + px1 * cosY + pz1 * sinY;
            p[i][1] = cy + py1;
            p[i][2] = cz - px1 * sinY + pz1 * cosY;
        }

        // +Z face
        addQuad(p[0][0], p[0][1], p[0][2], p[1][0], p[1][1], p[1][2],
                p[2][0], p[2][1], p[2][2], p[3][0], p[3][1], p[3][2], argb);
        // -Z face
        addQuad(p[4][0], p[4][1], p[4][2], p[5][0], p[5][1], p[5][2],
                p[6][0], p[6][1], p[6][2], p[7][0], p[7][1], p[7][2], argb);
        // +X face
        addQuad(p[1][0], p[1][1], p[1][2], p[4][0], p[4][1], p[4][2],
                p[7][0], p[7][1], p[7][2], p[2][0], p[2][1], p[2][2], argb);
        // -X face
        addQuad(p[5][0], p[5][1], p[5][2], p[0][0], p[0][1], p[0][2],
                p[3][0], p[3][1], p[3][2], p[6][0], p[6][1], p[6][2], argb);
        // +Y top
        addQuad(p[3][0], p[3][1], p[3][2], p[2][0], p[2][1], p[2][2],
                p[7][0], p[7][1], p[7][2], p[6][0], p[6][1], p[6][2], argb);
        // -Y bottom
        addQuad(p[5][0], p[5][1], p[5][2], p[4][0], p[4][1], p[4][2],
                p[1][0], p[1][1], p[1][2], p[0][0], p[0][1], p[0][2], argb);
    }

    /**
     * Tapered frustum box centered horizontally at (cx, cz), spanning y from baseY to baseY + height.
     */
    public void addTaperedBox(float cx, float baseY, float cz,
                              float botSX, float botSZ, float topSX, float topSZ,
                              float height, int argb) {
        addTaperedBoxOffset(cx, baseY, cz, botSX, botSZ, topSX, topSZ, 0f, height, argb);
    }

    public void addTaperedBoxOffset(float cx, float baseY, float cz,
                                    float botSX, float botSZ, float topSX, float topSZ,
                                    float topOffsetX, float height, int argb) {
        float bhx = botSX * 0.5f, bhz = botSZ * 0.5f;
        float thx = topSX * 0.5f, thz = topSZ * 0.5f;
        float y0 = baseY, y1 = baseY + height;
        float tx = cx + topOffsetX;

        // Bottom vertices
        float b0x = cx - bhx, b0z = cz + bhz;
        float b1x = cx + bhx, b1z = cz + bhz;
        float b2x = cx + bhx, b2z = cz - bhz;
        float b3x = cx - bhx, b3z = cz - bhz;

        // Top vertices
        float t0x = tx - thx, t0z = cz + thz;
        float t1x = tx + thx, t1z = cz + thz;
        float t2x = tx + thx, t2z = cz - thz;
        float t3x = tx - thx, t3z = cz - thz;

        addQuad(b0x, y0, b0z, b1x, y0, b1z, t1x, y1, t1z, t0x, y1, t0z, argb); // +Z
        addQuad(b2x, y0, b2z, b3x, y0, b3z, t3x, y1, t3z, t2x, y1, t2z, argb); // -Z
        addQuad(b1x, y0, b1z, b2x, y0, b2z, t2x, y1, t2z, t1x, y1, t1z, argb); // +X
        addQuad(b3x, y0, b3z, b0x, y0, b0z, t0x, y1, t0z, t3x, y1, t3z, argb); // -X
        addQuad(t0x, y1, t0z, t1x, y1, t1z, t2x, y1, t2z, t3x, y1, t3z, argb); // Top
        addQuad(b3x, y0, b3z, b2x, y0, b2z, b1x, y0, b1z, b0x, y0, b0z, argb); // Bottom
    }

    /**
     * Pitched gable roof for village houses.
     */
    public void addGableRoof(float cx, float baseY, float cz, float sx, float sz,
                             float ridgeH, boolean ridgeAlongX, int roofColor, int gableWallColor) {
        float hx = sx * 0.5f;
        float hz = sz * 0.5f;
        float topY = baseY + ridgeH;

        if (ridgeAlongX) {
            // Ridge runs along X from cx-hx to cx+hx at cz
            // +Z slope
            addQuad(cx - hx, baseY, cz + hz, cx + hx, baseY, cz + hz,
                    cx + hx, topY, cz, cx - hx, topY, cz, roofColor);
            // -Z slope
            addQuad(cx + hx, baseY, cz - hz, cx - hx, baseY, cz - hz,
                    cx - hx, topY, cz, cx + hx, topY, cz, roofColor);
            // +X gable triangle
            addTri(cx + hx, baseY, cz + hz, cx + hx, baseY, cz - hz, cx + hx, topY, cz, gableWallColor);
            // -X gable triangle
            addTri(cx - hx, baseY, cz - hz, cx - hx, baseY, cz + hz, cx - hx, topY, cz, gableWallColor);
            // Bottom cap
            addQuad(cx - hx, baseY, cz - hz, cx + hx, baseY, cz - hz,
                    cx + hx, baseY, cz + hz, cx - hx, baseY, cz + hz, gableWallColor);
        } else {
            // Ridge runs along Z from cz-hz to cz+hz at cx
            // +X slope
            addQuad(cx + hx, baseY, cz + hz, cx + hx, baseY, cz - hz,
                    cx, topY, cz - hz, cx, topY, cz + hz, roofColor);
            // -X slope
            addQuad(cx - hx, baseY, cz - hz, cx - hx, baseY, cz + hz,
                    cx, topY, cz + hz, cx, topY, cz - hz, roofColor);
            // +Z gable triangle
            addTri(cx - hx, baseY, cz + hz, cx + hx, baseY, cz + hz, cx, topY, cz + hz, gableWallColor);
            // -Z gable triangle
            addTri(cx + hx, baseY, cz - hz, cx - hx, baseY, cz - hz, cx, topY, cz - hz, gableWallColor);
            // Bottom cap
            addQuad(cx - hx, baseY, cz - hz, cx + hx, baseY, cz - hz,
                    cx + hx, baseY, cz + hz, cx - hx, baseY, cz + hz, gableWallColor);
        }
    }

    public void addCylinderX(float cx, float cy, float cz, float r1, float r2, float length,
                             int segments, int argb) {
        float x0 = cx - length * 0.5f;
        float x1 = cx + length * 0.5f;
        for (int i = 0; i < segments; i++) {
            double a0 = 2.0 * Math.PI * i / segments;
            double a1 = 2.0 * Math.PI * (i + 1) / segments;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            float y00 = cy + c0 * r1, z00 = cz + s0 * r1;
            float y01 = cy + c1 * r1, z01 = cz + s1 * r1;
            float y10 = cy + c0 * r2, z10 = cz + s0 * r2;
            float y11 = cy + c1 * r2, z11 = cz + s1 * r2;

            addQuad(x0, y01, z01, x0, y00, z00, x1, y10, z10, x1, y11, z11, argb);
            if (r1 > 0.001f) addTri(x0, cy, cz, x0, y00, z00, x0, y01, z01, argb);
            if (r2 > 0.001f) addTri(x1, cy, cz, x1, y11, z11, x1, y10, z10, argb);
        }
    }

    public void addCylinderY(float cx, float baseY, float cz, float rBot, float rTop, float height,
                             int segments, int argb) {
        float y0 = baseY;
        float y1 = baseY + height;
        for (int i = 0; i < segments; i++) {
            double a0 = 2.0 * Math.PI * i / segments;
            double a1 = 2.0 * Math.PI * (i + 1) / segments;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            float x00 = cx + c0 * rBot, z00 = cz + s0 * rBot;
            float x01 = cx + c1 * rBot, z01 = cz + s1 * rBot;
            float x10 = cx + c0 * rTop, z10 = cz + s0 * rTop;
            float x11 = cx + c1 * rTop, z11 = cz + s1 * rTop;

            addQuad(x00, y0, z00, x01, y0, z01, x11, y1, z11, x10, y1, z10, argb);
            if (rBot > 0.001f) addTri(cx, y0, cz, x01, y0, z01, x00, y0, z00, argb);
            if (rTop > 0.001f) addTri(cx, y1, cz, x10, y1, z10, x11, y1, z11, argb);
        }
    }

    public void addCylinderZ(float cx, float cy, float cz, float r, float length,
                             int segments, int argb) {
        float z0 = cz - length * 0.5f;
        float z1 = cz + length * 0.5f;
        for (int i = 0; i < segments; i++) {
            double a0 = 2.0 * Math.PI * i / segments;
            double a1 = 2.0 * Math.PI * (i + 1) / segments;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            float x00 = cx + c0 * r, y00 = cy + s0 * r;
            float x01 = cx + c1 * r, y01 = cy + s1 * r;

            addQuad(x00, y00, z1, x01, y01, z1, x01, y01, z0, x00, y00, z0, argb);
            addTri(cx, cy, z1, x01, y01, z1, x00, y00, z1, argb);
            addTri(cx, cy, z0, x00, y00, z0, x01, y01, z0, argb);
        }
    }

    public void addSphere(float cx, float cy, float cz, float rx, float ry, float rz,
                          int rings, int sectors, int argb) {
        float r = red(argb), g = green(argb), b = blue(argb);
        for (int i = 0; i < rings; i++) {
            float v0 = (float) i / rings;
            float v1 = (float) (i + 1) / rings;
            double phi0 = -Math.PI * 0.5 + v0 * Math.PI;
            double phi1 = -Math.PI * 0.5 + v1 * Math.PI;

            for (int j = 0; j < sectors; j++) {
                double th0 = 2.0 * Math.PI * j / sectors;
                double th1 = 2.0 * Math.PI * (j + 1) / sectors;

                float nx00 = (float) (Math.cos(phi0) * Math.cos(th0));
                float ny00 = (float) Math.sin(phi0);
                float nz00 = (float) (Math.cos(phi0) * Math.sin(th0));

                float nx01 = (float) (Math.cos(phi0) * Math.cos(th1));
                float ny01 = (float) Math.sin(phi0);
                float nz01 = (float) (Math.cos(phi0) * Math.sin(th1));

                float nx10 = (float) (Math.cos(phi1) * Math.cos(th0));
                float ny10 = (float) Math.sin(phi1);
                float nz10 = (float) (Math.cos(phi1) * Math.sin(th0));

                float nx11 = (float) (Math.cos(phi1) * Math.cos(th1));
                float ny11 = (float) Math.sin(phi1);
                float nz11 = (float) (Math.cos(phi1) * Math.sin(th1));

                // Tri 1
                addVertex(cx + nx00 * rx, cy + ny00 * ry, cz + nz00 * rz, nx00, ny00, nz00, r, g, b);
                addVertex(cx + nx10 * rx, cy + ny10 * ry, cz + nz10 * rz, nx10, ny10, nz10, r, g, b);
                addVertex(cx + nx11 * rx, cy + ny11 * ry, cz + nz11 * rz, nx11, ny11, nz11, r, g, b);
                // Tri 2
                addVertex(cx + nx00 * rx, cy + ny00 * ry, cz + nz00 * rz, nx00, ny00, nz00, r, g, b);
                addVertex(cx + nx11 * rx, cy + ny11 * ry, cz + nz11 * rz, nx11, ny11, nz11, r, g, b);
                addVertex(cx + nx01 * rx, cy + ny01 * ry, cz + nz01 * rz, nx01, ny01, nz01, r, g, b);
            }
        }
    }

    public void addRingY(float cx, float y, float cz, float innerR, float outerR,
                         int segments, int argb) {
        float r = red(argb), g = green(argb), b = blue(argb);
        for (int i = 0; i < segments; i++) {
            double a0 = 2.0 * Math.PI * i / segments;
            double a1 = 2.0 * Math.PI * (i + 1) / segments;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            float ix0 = cx + c0 * innerR, iz0 = cz + s0 * innerR;
            float ox0 = cx + c0 * outerR, oz0 = cz + s0 * outerR;
            float ix1 = cx + c1 * innerR, iz1 = cz + s1 * innerR;
            float ox1 = cx + c1 * outerR, oz1 = cz + s1 * outerR;

            addVertex(ix0, y, iz0, 0f, 1f, 0f, r, g, b);
            addVertex(ox0, y, oz0, 0f, 1f, 0f, r, g, b);
            addVertex(ox1, y, oz1, 0f, 1f, 0f, r, g, b);

            addVertex(ix0, y, iz0, 0f, 1f, 0f, r, g, b);
            addVertex(ox1, y, oz1, 0f, 1f, 0f, r, g, b);
            addVertex(ix1, y, iz1, 0f, 1f, 0f, r, g, b);
        }
    }

    /**
     * Uploads mesh vertex data to a GPU VBO on the GL thread.
     */
    public void uploadToGpu() {
        if (vertexCount == 0) return;
        ByteBuffer bb = ByteBuffer.allocateDirect(floatCount * 4);
        bb.order(ByteOrder.nativeOrder());
        FloatBuffer fb = bb.asFloatBuffer();
        fb.put(data, 0, floatCount);
        fb.position(0);

        int[] bufs = new int[1];
        GLES20.glGenBuffers(1, bufs, 0);
        if (bufs[0] != 0) {
            vboId = bufs[0];
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId);
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, floatCount * 4, fb, GLES20.GL_STATIC_DRAW);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
            data = null; // Free heap once on GPU
            cpuBuffer = null;
        } else {
            cpuBuffer = fb;
        }
        finalized = true;
    }

    public void draw(int aPosLoc, int aNormalLoc, int aColorLoc) {
        if (vertexCount == 0) return;
        if (!finalized) {
            uploadToGpu();
        }
        if (vboId != 0) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId);
            GLES20.glEnableVertexAttribArray(aPosLoc);
            GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0);
            GLES20.glEnableVertexAttribArray(aNormalLoc);
            GLES20.glVertexAttribPointer(aNormalLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 12);
            GLES20.glEnableVertexAttribArray(aColorLoc);
            GLES20.glVertexAttribPointer(aColorLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 24);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        } else if (cpuBuffer != null) {
            cpuBuffer.position(0);
            GLES20.glEnableVertexAttribArray(aPosLoc);
            GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, cpuBuffer);
            cpuBuffer.position(3);
            GLES20.glEnableVertexAttribArray(aNormalLoc);
            GLES20.glVertexAttribPointer(aNormalLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, cpuBuffer);
            cpuBuffer.position(6);
            GLES20.glEnableVertexAttribArray(aColorLoc);
            GLES20.glVertexAttribPointer(aColorLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, cpuBuffer);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount);
        }
    }
}


