"""Controlled surfaceless OpenGL fixture around the unmodified production shader pair."""
import ctypes as C
import importlib.util
import json
from pathlib import Path
import numpy as np
ROOT=Path(__file__).resolve().parents[3]
spec=importlib.util.spec_from_file_location('compile_far_mesh',ROOT/'tools/ai/farmesh_objects_review/run_shader_compile.py')
compile_module=importlib.util.module_from_spec(spec);spec.loader.exec_module(compile_module)
signature=compile_module.signature

class Fixture:
    def __init__(self,gl,program,width=1,height=1):
        self.gl=gl;self.program=program;self.width=width;self.height=height
        self.uniform_location=self.fn('glGetUniformLocation',C.c_int,C.c_uint,C.c_char_p)
        self.attribute=self.fn('glGetAttribLocation',C.c_int,C.c_uint,C.c_char_p)
        self.uniforms={(integer,n):self.fn(f'glUniform{n}{suffix}',None,C.c_int,*([ctype]*n))
                       for integer,suffix,ctype in [(False,'f',C.c_float),(True,'i',C.c_int)] for n in range(1,5)}
        self.fn('glUseProgram',None,C.c_uint)(program)
        self.matrix_function=self.fn('glUniformMatrix4fv',None,C.c_int,C.c_int,C.c_ubyte,C.POINTER(C.c_float))
        for value in json.loads((compile_module.SHADERS/'far_mesh.json').read_text())['uniforms']:
            if value['type']=='matrix4x4':self.matrix(value['name'],np.array(value['values']).reshape(4,4).T)
            elif value['count']<=4:self.uniform(value['name'],*value['values'],integer=value['type']=='int')
        values={'FarFog':(100000,100001),'FarOrigin':(8,0,8),'FarPass':(0,),'FarMode':(0,),'FarArt':(0,),
                'FarLight':(0,1,1,1),'FarDh':(0,0,0,0),'FarNearOrigin':(0,0,0),'FarVanillaSquare':(0,0,0,0),
                'FarCurve':(0,),'FarCurveFrom':(0,),'FarFade':(0,0,0),'FarAo':(0,),'FarOptics':(0,),
                'FarHighAir':(0,),'FarSkyParams':(0,0,1),'FarWaterLight':(.99,.99,.99),'FarGlow':(0,),
                'FarLandLit':(0,),'FarWaterDiag':(0,),'FarDebug':(0,),'FarCloud':(0,0,0,0),'FarCloudSun':(0,0,0,0),
                'FarObject':(1,),'FarObjectLod':(0,),'FarObjectLighting':(1,),'FarObjectShadowReady':(0,),
                'FarAirSun':(.7,.7,0),'SunDir':(.7,.7,0),'SunColour':(.8,.75,.6),'Ambient':(.8,.8,.8),
                'AmbientFloor':(.3,.3,.3),'FarDhOwnershipRadius':(100,), 'FarDhCoverageCameraFraction':(0,0)}
        for name,v in values.items():self.uniform(name,*v)
        self.uniform('FarDhCoverageCameraCell',0,0,integer=True);self.uniform('FarDhCoverageLevels',1,integer=True)
        self.gen_textures=self.fn('glGenTextures',None,C.c_int,C.POINTER(C.c_uint))
        self.textures=(C.c_uint*9)();self.gen_textures(9,self.textures)
        self.active=self.fn('glActiveTexture',None,C.c_uint);self.bind=self.fn('glBindTexture',None,C.c_uint,C.c_uint)
        self.image=self.fn('glTexImage2D',None,C.c_uint,C.c_int,C.c_int,C.c_int,C.c_int,C.c_int,C.c_uint,C.c_uint,C.c_void_p)
        self.parameter=self.fn('glTexParameteri',None,C.c_uint,C.c_uint,C.c_int)
        for i in range(9):
            self.active(0x84c0+i);self.bind(0x0de1,self.textures[i])
            for enum,v in [(0x2801,0x2600),(0x2800,0x2600),(0x2802,0x812f),(0x2803,0x812f)]:self.parameter(0x0de1,enum,v)
            if i<6:self.texture(i,np.array([[[70,145,50,255] if i!=2 else [110,150,190,255]]],np.uint8))
        for i,name in enumerate(['Sampler0','Sampler1','Sampler2','DhDepth','McDepth','MacroMap','FarDhCoverage','FarObjectShadow','FarObjectLightmap']):self.uniform(name,i,integer=True)
        self.owners();self.shadow(np.zeros((768,512,4),np.int32));self.lightmap()
        self.vao=(C.c_uint*1)();self.fn('glGenVertexArrays',None,C.c_int,C.POINTER(C.c_uint))(1,self.vao)
        self.fn('glBindVertexArray',None,C.c_uint)(self.vao[0])
        self.buffer=(C.c_uint*1)();self.fn('glGenBuffers',None,C.c_int,C.POINTER(C.c_uint))(1,self.buffer)
        self.fn('glBindBuffer',None,C.c_uint,C.c_uint)(0x8892,self.buffer[0])
        self.buffer_data=self.fn('glBufferData',None,C.c_uint,C.c_ssize_t,C.c_void_p,C.c_uint)
        self.enable_attribute=self.fn('glEnableVertexAttribArray',None,C.c_uint)
        self.vertex_pointer=self.fn('glVertexAttribPointer',None,C.c_uint,C.c_int,C.c_uint,C.c_ubyte,C.c_int,C.c_void_p)
        self.integer_pointer=self.fn('glVertexAttribIPointer',None,C.c_uint,C.c_int,C.c_uint,C.c_int,C.c_void_p)
        self.attrib4=self.fn('glVertexAttrib4f',None,C.c_uint,C.c_float,C.c_float,C.c_float,C.c_float)
        self.attrib3=self.fn('glVertexAttrib3f',None,C.c_uint,C.c_float,C.c_float,C.c_float)
        self.attrib2=self.fn('glVertexAttrib2f',None,C.c_uint,C.c_float,C.c_float)
        self.attrib_integer=self.fn('glVertexAttribI4i',None,C.c_uint,C.c_int,C.c_int,C.c_int,C.c_int)
        self.clear_color=self.fn('glClearColor',None,C.c_float,C.c_float,C.c_float,C.c_float)
        self.clear=self.fn('glClear',None,C.c_uint);self.draw=self.fn('glDrawArrays',None,C.c_uint,C.c_int,C.c_int)
        self.read=self.fn('glReadPixels',None,C.c_int,C.c_int,C.c_int,C.c_int,C.c_uint,C.c_uint,C.c_void_p)
        self.error=self.fn('glGetError',C.c_uint)
        self.fn('glViewport',None,C.c_int,C.c_int,C.c_int,C.c_int)(0,0,width,height)
        for capability in [0x0be2,0x0b71,0x0b44,0x8db9]:self.fn('glDisable',None,C.c_uint)(capability)
        if width>1 or height>1:self.fbo()
    def fn(self,name,result,*args):return signature(self.gl,name,result,*args)
    def uniform(self,name,*values,integer=False):
        where=self.uniform_location(self.program,name.encode())
        if where>=0:self.uniforms[integer,len(values)](where,*values)
    def matrix(self,name,values):
        where=self.uniform_location(self.program,name.encode())
        if where>=0:self.matrix_function(where,1,0,np.ascontiguousarray(np.asarray(values,dtype=np.float32).T).ctypes.data_as(C.POINTER(C.c_float)))
    def texture(self,unit,array):
        a=np.ascontiguousarray(array);self.active(0x84c0+unit);self.bind(0x0de1,self.textures[unit])
        integer=a.dtype==np.int32
        self.image(0x0de1,0,0x8d82 if integer else 0x8058,a.shape[1],a.shape[0],0,0x8d99 if integer else 0x1908,0x1404 if integer else 0x1401,a.ctypes.data)
    def owners(self,dh=0,vanilla=0,fine=0,coarse=0):self.texture(6,np.array([[[0,0,0,2]],[[1,1,0,0]],[[dh,vanilla,fine,coarse]]],np.int32))
    def shadow(self,array):self.texture(7,array)
    def lightmap(self,day=1,weather=1):
        # Controlled lightmap, not an assertion that these values duplicate every game's brightness option.
        a=np.empty((16,16,4),np.uint8)
        for sky in range(16):
            for block in range(16):
                b=block/15;s=.035+day*weather*(sky/15)**1.5*.965
                a[sky,block,:3]=np.clip(np.maximum(np.array([1,.78,.53])*b,np.array([.96,.98,1])*s)*255,0,255);a[sky,block,3]=255
        self.texture(8,a)
    def fbo(self):
        f=(C.c_uint*1)();self.fn('glGenFramebuffers',None,C.c_int,C.POINTER(C.c_uint))(1,f);self.fn('glBindFramebuffer',None,C.c_uint,C.c_uint)(0x8d40,f[0])
        texture=(C.c_uint*1)();self.gen_textures(1,texture);self.bind(0x0de1,texture[0])
        self.image(0x0de1,0,0x8058,self.width,self.height,0,0x1908,0x1401,None)
        self.fn('glFramebufferTexture2D',None,C.c_uint,C.c_uint,C.c_uint,C.c_uint,C.c_int)(0x8d40,0x8ce0,0x0de1,texture[0],0)
        rb=(C.c_uint*1)();self.fn('glGenRenderbuffers',None,C.c_int,C.POINTER(C.c_uint))(1,rb)
        self.fn('glBindRenderbuffer',None,C.c_uint,C.c_uint)(0x8d41,rb[0]);self.fn('glRenderbufferStorage',None,C.c_uint,C.c_uint,C.c_int,C.c_int)(0x8d41,0x81a6,self.width,self.height)
        self.fn('glFramebufferRenderbuffer',None,C.c_uint,C.c_uint,C.c_uint,C.c_uint)(0x8d40,0x8d00,0x8d41,rb[0])
        if self.fn('glCheckFramebufferStatus',C.c_uint,C.c_uint)(0x8d40)!=0x8cd5:raise AssertionError('scene framebuffer incomplete')
        for i in range(9):self.active(0x84c0+i);self.bind(0x0de1,self.textures[i])
    def triangle(self):
        data=np.array([-1,-1,-.5,3,-1,-.5,-1,3,-.5],np.float32)
        self.buffer_data(0x8892,data.nbytes,data.ctypes.data,0x88e4)
        at=self.attribute(self.program,b'Position');self.enable_attribute(at);self.vertex_pointer(at,3,0x1406,0,0,None)
    def constants(self,rgb=(.8,.15,.05),normal=(0,1,0),ao=1,light=0xf0,lava=False,alpha=1):
        for name,fn,values in [('Color',self.attrib4,(*rgb,alpha)),('Normal',self.attrib3,normal),('UV0',self.attrib2,(int(lava),ao)),('UV2',self.attrib_integer,(light,-1,0,0))]:
            at=self.attribute(self.program,name.encode())
            if at>=0:fn(at,*values)
    def vertices(self,data):
        data=np.frombuffer(data,dtype=np.uint8);self.buffer_data(0x8892,data.nbytes,data.ctypes.data,0x88e4)
        for name,n,typ,norm,offset in [('Position',3,0x1406,0,0),('UV0',2,0x1406,0,12),('Color',4,0x1401,1,20),('Normal',3,0x1400,1,24),('UV2',2,0x1402,0,28)]:
            at=self.attribute(self.program,name.encode())
            if at<0:continue
            self.enable_attribute(at)
            if name=='UV2':self.integer_pointer(at,n,typ,32,C.c_void_p(offset))
            else:self.vertex_pointer(at,n,typ,norm,32,C.c_void_p(offset))
        return len(data)//32
    def render(self,count=3,bg=(0,0,0,0)):
        self.clear_color(*bg);self.clear(0x4000|0x0100);self.draw(0x0004,0,count)
        out=np.empty((self.height,self.width,4),np.uint8);self.read(0,0,self.width,self.height,0x1908,0x1401,out.ctypes.data)
        e=self.error()
        if e:raise AssertionError(f'OpenGL error 0x{e:x}')
        return out[::-1].copy()
