package com.divehub.app.services

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Reinhard LAB LUT in display-referred RGB (same 8-bit path as UVM / iOS).
 * Avoids Media3 [androidx.media3.effect.SingleColorLut], which runs in linear light.
 */
@UnstableApi
class LabLutGlEffect(
    private val cube: Array<Array<IntArray>>,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram {
        if (useHdr) {
            throw VideoFrameProcessingException("LAB LUT does not support HDR")
        }
        return LabLutShaderProgram(cube)
    }
}

@UnstableApi
private class LabLutShaderProgram(
    private val cube: Array<Array<IntArray>>,
) : BaseGlShaderProgram(/* useHighPrecisionColorComponents = */ false, /* texturePoolCapacity = */ 1) {

    private val n: Int = cube.size
    private val glProgram: GlProgram = GlProgram(VERTEX, FRAGMENT).apply {
        setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
        )
        val identity = GlUtil.create4x4IdentityMatrix()
        setFloatsUniform("uTransformationMatrix", identity)
        setFloatsUniform("uTexTransformationMatrix", identity)
        setFloatUniform("uN", n.toFloat())
    }
    private var lutTexId = 0

    override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            ensureLutTexture()
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex = */ 0)
            glProgram.setSamplerTexIdUniform("uLut", lutTexId, /* texUnitIndex = */ 1)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, /* first = */ 0, /* count = */ 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        super.release()
        if (lutTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(lutTexId), 0)
            lutTexId = 0
        }
        try {
            glProgram.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    private fun ensureLutTexture() {
        if (lutTexId != 0) return
        val width = n * n
        val height = n
        val bytes = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
        for (g in 0 until n) {
            for (b in 0 until n) {
                for (r in 0 until n) {
                    val c = cube[r][g][b]
                    bytes.put(Color.red(c).toByte())
                    bytes.put(Color.green(c).toByte())
                    bytes.put(Color.blue(c).toByte())
                    bytes.put(0xFF.toByte())
                }
            }
        }
        bytes.rewind()
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        lutTexId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_RGBA,
            width,
            height,
            0,
            GLES20.GL_RGBA,
            GLES20.GL_UNSIGNED_BYTE,
            bytes,
        )
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    private companion object {
        const val VERTEX = """
#version 100
attribute vec4 aFramePosition;
uniform mat4 uTransformationMatrix;
uniform mat4 uTexTransformationMatrix;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = uTransformationMatrix * aFramePosition;
  vec4 texturePosition = vec4(aFramePosition.x * 0.5 + 0.5,
      aFramePosition.y * 0.5 + 0.5, 0.0, 1.0);
  vTexSamplingCoord = (uTexTransformationMatrix * texturePosition).xy;
}
"""

        const val FRAGMENT = """
#version 100
precision highp float;
varying vec2 vTexSamplingCoord;
uniform sampler2D uTexSampler;
uniform sampler2D uLut;
uniform float uN;
vec3 lutFetch(float r, float g, float b) {
  vec2 uv = vec2((r + b * uN + 0.5) / (uN * uN), (g + 0.5) / uN);
  return texture2D(uLut, uv).rgb;
}
vec3 applyLut(vec3 rgb) {
  float n1 = uN - 1.0;
  vec3 p = clamp(rgb, 0.0, 1.0) * n1;
  vec3 i0 = floor(p);
  vec3 i1 = min(i0 + 1.0, vec3(n1));
  vec3 f = p - i0;
  vec3 c000 = lutFetch(i0.r, i0.g, i0.b);
  vec3 c001 = lutFetch(i0.r, i0.g, i1.b);
  vec3 c010 = lutFetch(i0.r, i1.g, i0.b);
  vec3 c011 = lutFetch(i0.r, i1.g, i1.b);
  vec3 c100 = lutFetch(i1.r, i0.g, i0.b);
  vec3 c101 = lutFetch(i1.r, i0.g, i1.b);
  vec3 c110 = lutFetch(i1.r, i1.g, i0.b);
  vec3 c111 = lutFetch(i1.r, i1.g, i1.b);
  vec3 c00 = mix(c000, c001, f.b);
  vec3 c01 = mix(c010, c011, f.b);
  vec3 c10 = mix(c100, c101, f.b);
  vec3 c11 = mix(c110, c111, f.b);
  vec3 c0 = mix(c00, c01, f.g);
  vec3 c1 = mix(c10, c11, f.g);
  return mix(c0, c1, f.r);
}
void main() {
  vec4 s = texture2D(uTexSampler, vTexSamplingCoord);
  gl_FragColor = vec4(applyLut(s.rgb), s.a);
}
"""
    }
}
