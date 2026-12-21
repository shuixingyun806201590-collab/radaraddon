// Optional rebuild with @webgpu/glslang 0.0.15. The runtime uses only SPIR-V.
const fs=require('fs');
const path=require('path');
require('@webgpu/glslang')().then(compiler=>{
 const shader=compiler.compileGLSL(fs.readFileSync(path.join(__dirname,'detail.comp'),'utf8'),'compute');
 fs.writeFileSync(path.join(__dirname,'resources/haihou_detail.spv'),Buffer.from(shader.buffer,shader.byteOffset,shader.byteLength));
});
