package app.lingxi

import android.content.Context
import android.graphics.*
import android.opengl.*
import android.opengl.EGL14.*
import android.opengl.GLES30.*
import android.os.Handler
import android.os.HandlerThread
import android.view.TextureView
import org.json.JSONObject
import java.nio.*
import kotlin.math.*

class Ocean(c:Context,private val limited:Boolean,private val fallback:()->Unit):TextureView(c),TextureView.SurfaceTextureListener {
 private val worker=HandlerThread("Lingxi GL").apply{start()}
 private val h=Handler(worker.looper)
 private var indexCount=0
 private var upscale=0
 private var egl:EGLDisplay=EGL_NO_DISPLAY
 private var window:EGLSurface=EGL_NO_SURFACE
 private var contextGL:EGLContext=EGL_NO_CONTEXT
 private var program=0
 private var tex=0
 private var current=-1
 private var eyes=FloatArray(4)
 private val rig by lazy {JSONObject(resources.assets.open("rig.json").bufferedReader().use{it.readText()}).getJSONArray("sprites")}
 private val locations=HashMap<String,Int>()
 private fun u(name:String)=locations.getOrPut(name){glGetUniformLocation(program,name)}
 private val n=if(limited)64 else 96
 private var target:SurfaceTexture?=null
 private var w=0;private var ht=0
 init{isOpaque=false;surfaceTextureListener=this}
 override fun onSurfaceTextureAvailable(st:SurfaceTexture,width:Int,height:Int){
    h.post{target=st;w=width;ht=height;guardGl{startGl(st)}}
 }
 override fun onSurfaceTextureSizeChanged(st:SurfaceTexture,width:Int,height:Int){h.post{w=width;ht=height}}
 override fun onSurfaceTextureUpdated(st:SurfaceTexture){}
 override fun onSurfaceTextureDestroyed(st:SurfaceTexture):Boolean{
    h.post{stopGl();target=null;st.release()};return false
 }
 override fun onDetachedFromWindow(){super.onDetachedFromWindow();h.post{stopGl();worker.quitSafely()}}
 private var failed=false
 private var retrying=false
 private inline fun guardGl(block:()->Unit){
    if(failed)return
    try{block()}catch(e:Exception){
        failed=true
        android.util.Log.w("Lingxi","Using canvas companion",e)
        runCatching{stopGl()}
        post{fallback()}
    }
 }
 private fun stopGl(){
    if(egl!=EGL_NO_DISPLAY){
        eglMakeCurrent(egl,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)
        if(window!=EGL_NO_SURFACE)eglDestroySurface(egl,window)
        if(contextGL!=EGL_NO_CONTEXT)eglDestroyContext(egl,contextGL)
        eglTerminate(egl)
    }
    window=EGL_NO_SURFACE;contextGL=EGL_NO_CONTEXT
    egl=EGL_NO_DISPLAY;current=-1;tex=0;upscale=0;locations.clear()
 }
 private fun startGl(st:SurfaceTexture){
    egl=eglGetDisplay(EGL_DEFAULT_DISPLAY)
    check(eglInitialize(egl,IntArray(2),0,IntArray(2),0))
    val cfg=arrayOfNulls<EGLConfig>(1)
    val spec=intArrayOf(EGL_RENDERABLE_TYPE,64,EGL_SURFACE_TYPE,EGL_WINDOW_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_NONE)
    check(eglChooseConfig(egl,spec,0,cfg,0,1,IntArray(1),0))
    check(cfg[0]!=null)
    contextGL=eglCreateContext(egl,cfg[0],EGL_NO_CONTEXT,intArrayOf(EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE),0)
    check(contextGL!=EGL_NO_CONTEXT)
    window=eglCreateWindowSurface(egl,cfg[0],st,intArrayOf(EGL_NONE),0)
    check(window!=EGL_NO_SURFACE)
    check(eglMakeCurrent(egl,window,window,contextGL))
    program=compile("partner")
    glUseProgram(program)
    val v=ByteBuffer.allocateDirect((n+1)*(n+1)*8).order(ByteOrder.nativeOrder()).asFloatBuffer()
    for(y in 0..n)for(x in 0..n)v.put(x.toFloat()/n).put(y.toFloat()/n)
    v.flip()
    val buffers=IntArray(2);glGenBuffers(2,buffers,0)
    glBindBuffer(GL_ARRAY_BUFFER,buffers[0]);glBufferData(GL_ARRAY_BUFFER,v.remaining()*4,v,GL_STATIC_DRAW)
    glVertexAttribPointer(0,2,GL_FLOAT,false,8,0);glEnableVertexAttribArray(0)
    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,buffers[1])
    glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA)
 }
 private fun compile(prefix:String):Int{
    val program=glCreateProgram()
    for((file,type) in listOf("$prefix.vert" to GL_VERTEX_SHADER,"$prefix.frag" to GL_FRAGMENT_SHADER)){
        val shader=glCreateShader(type)
        val code=resources.assets.open(file).bufferedReader().use{it.readText()}
        glShaderSource(shader,code);glCompileShader(shader)
        val status=IntArray(1);glGetShaderiv(shader,GL_COMPILE_STATUS,status,0)
        check(status[0]!=0){glGetShaderInfoLog(shader)}
        glAttachShader(program,shader);glDeleteShader(shader)
    }
    glBindAttribLocation(program,0,"grid");glLinkProgram(program)
    val status=IntArray(1);glGetProgramiv(program,GL_LINK_STATUS,status,0)
    check(status[0]!=0){glGetProgramInfoLog(program)}
    return program
 }
 private fun newTexture():Int{
    val status=IntArray(1)
    glGenTextures(1,status,0);glBindTexture(GL_TEXTURE_2D,status[0])
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
    return status[0]
 }
 private fun loadSkin(kind:Int){
    val row=rig.getJSONObject(kind)
    eyes=FloatArray(4){row.getJSONArray("eyes").getInt(it).toFloat()}
    val b=resources.assets.open(row.getString("source")).use{
        BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inPremultiplied=false})
    }!!
    val width=b.width;val height=b.height
    val pixels=IntArray(width*height)
    b.getPixels(pixels,0,width,0,0,width,height)
    val ids=meshIndices(pixels,width,height,n)
    val idx=ByteBuffer.allocateDirect(ids.size*2).order(ByteOrder.nativeOrder()).asShortBuffer()
    idx.put(ids);idx.flip();indexCount=ids.size
    glBufferData(GL_ELEMENT_ARRAY_BUFFER,indexCount*2,idx,GL_STATIC_DRAW)
    if(tex!=0)glDeleteTextures(1,intArrayOf(tex),0)
    tex=newTexture()
    GLUtils.texImage2D(GL_TEXTURE_2D,0,b,0);b.recycle()
    if(!limited && width==512 && height==512 && min(w,ht)>760){
        if(upscale==0)upscale=runCatching{compile("reconstruct")}.getOrDefault(-1)
        if(upscale>0)reconstruct()
    }
    glBindTexture(GL_TEXTURE_2D,tex)
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
    glGenerateMipmap(GL_TEXTURE_2D)
    check(glGetError()==GL_NO_ERROR)
    current=kind
 }
 private fun reconstruct(){
    val fb=IntArray(1)
    val output=newTexture()
    glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,1024,1024,0,GL_RGBA,GL_UNSIGNED_BYTE,null)
    glGenFramebuffers(1,fb,0)
    glBindFramebuffer(GL_FRAMEBUFFER,fb[0])
    glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,output,0)
    if(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE){
        glDisable(GL_BLEND);glUseProgram(upscale)
        glBindTexture(GL_TEXTURE_2D,tex)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glViewport(0,0,1024,1024)
        glDrawArrays(GL_TRIANGLES,0,3)
        glUseProgram(program);glEnable(GL_BLEND)
        glDeleteTextures(1,intArrayOf(tex),0);tex=output
    }else glDeleteTextures(1,intArrayOf(output),0)
    glBindFramebuffer(GL_FRAMEBUFFER,0)
    glDeleteFramebuffers(1,fb,0)
 }
 // Two reusable snapshots. A busy renderer always gets the newest pose next.
 private class Frame{
    val rgb=FloatArray(12);val drops=FloatArray(128)
    val swim=FloatArray(4);val motion=FloatArray(4);val state=FloatArray(4)
    var reef=false;var kind=0;var count=0;var dx=0f;var dy=0f;var side=0f;var width=0f;var height=0f
    var ratio=1f
 }
 private val gate=Any()
 private var pending=Frame()
 private var latest=Frame()
 private var scheduled=false
 private val render=Runnable{
    val frame=synchronized(gate){
        val f=pending;pending=latest;latest=f;scheduled=false;f
    }
    if(egl!=EGL_NO_DISPLAY && Monitor.visible)guardGl{present(frame)}
 }
 fun drawPet(kind:Int,l:Lighting,blink:Float,dx:Float,dy:Float,scale:Float,tap:Float,bend:Float,stroke:Float,lean:Float,joy:Float,notes:Liora?,logicalW:Float,logicalH:Float,ratio:Float){
    if(!isAvailable)return
    synchronized(gate){
        val f=pending
        f.reef=true;f.kind=kind;f.dx=dx;f.dy=dy;f.width=logicalW;f.height=logicalH;f.ratio=ratio
        f.side=min(logicalW,logicalH)*scale
        f.motion[0]=l.body;f.motion[1]=l.bass*.62f+l.hit*.55f+tap;f.motion[2]=l.mid;f.motion[3]=dx.coerceIn(-90f,90f)
        f.state[0]=l.phase;f.state[1]=blink;f.state[2]=l.high;f.state[3]=l.level
        f.swim[0]=bend;f.swim[1]=stroke;f.swim[2]=lean;f.swim[3]=joy
        l.colors.copyInto(f.rgb)
        f.count=notes?.count?:0
        if(f.count>0)notes!!.points.copyInto(f.drops,endIndex=f.count*4)
        if(scheduled){Diagnostics.glBusy++;return}
        scheduled=h.post(render)
    }
 }
 private fun present(f:Frame){
    if(w<=0 || ht<=0)return
    if(current!=f.kind)loadSkin(f.kind)
    Diagnostics.layerW=w;Diagnostics.layerH=ht
    glViewport(0,0,w,ht)
    glClearColor(0f,0f,0f,0f);glClear(GL_COLOR_BUFFER_BIT)
    glUniform1i(u("kind"),f.kind)
    glUniform1i(u("reef"),if(f.reef)1 else 0)
    glUniform4fv(u("swim"),1,f.swim,0)
    glUniform4fv(u("eyes"),1,eyes,0);glUniform3fv(u("colors[0]"),4,f.rgb,0)
    glUniform4fv(u("motion"),1,f.motion,0)
    glUniform4fv(u("state"),1,f.state,0)
    val sx=f.ratio/w;val sy=f.ratio/ht
    glUniform4f(u("canvasMap"),f.side*sx,f.side*sy,2*f.dx*sx,-2*f.dy*sy)
    glUniform1i(u("particles"),0)
    glDrawElements(GL_TRIANGLES,indexCount,GL_UNSIGNED_SHORT,0)
    if(f.count>0){
        val a=(f.width*f.ratio).roundToInt();val b=(f.height*f.ratio).roundToInt()
        glViewport((w-a)/2,(ht-b)/2,a,b)
        glUniform1i(u("particles"),1)
        glUniform2f(u("screen"),f.width,f.height)
        glUniform4fv(u("motes[0]"),f.count,f.drops,0)
        glDrawArrays(GL_TRIANGLES,0,f.count*6)
    }
    Diagnostics.gl++
    if(eglSwapBuffers(egl,window))retrying=false
    else{
        check(!retrying)
        retrying=true
        stopGl()
        target?.let{startGl(it)}
    }
 }
}
