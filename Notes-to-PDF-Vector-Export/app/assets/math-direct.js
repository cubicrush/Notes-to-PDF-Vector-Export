// Shared uncached ONNX decoder for CPU tests and offline WebView inference.
export function generationIds(cfg,gen){
 const startToken=gen.decoder_start_token_id??cfg.decoder_start_token_id??gen.bos_token_id??cfg.decoder?.bos_token_id;
 const eos=gen.eos_token_id??cfg.eos_token_id??cfg.decoder?.eos_token_id;
 const pad=gen.pad_token_id??cfg.pad_token_id??cfg.decoder?.pad_token_id;
 if(![startToken,eos,pad].every(Number.isInteger))throw Error('Missing generation token IDs.');
 return {startToken,eos,pad};
}
export async function decodeFormula(ort,encoder,decoder,pixels,tokenizer,{startToken,eos,pad},onProgress=()=>{}){
 if(!pixels||encoder.inputNames.length!==1||encoder.inputNames[0]!=='pixel_values')throw Error('Unsupported encoder inputs.');
 const ids=values=>new ort.Tensor('int64',BigInt64Array.from(values,BigInt),[1,values.length]);
 const input=new ort.Tensor('float32',pixels.data,pixels.dims);
 let encoded;
 try{
  encoded=await encoder.run({pixel_values:input});
  const hidden=encoded.last_hidden_state;
  if(!hidden||hidden.dims.length!==3)throw Error('Missing encoder hidden state.');
  const generated=[startToken];let ended=false;
  for(let step=0;step<128;step++){
   const feed={};let out;
   try{
    for(const name of decoder.inputNames){
     if(name==='input_ids'||name==='decoder_input_ids')feed[name]=ids(generated);
     else if(name==='encoder_hidden_states')feed[name]=hidden;
     else if(name==='encoder_attention_mask')feed[name]=ids(Array(hidden.dims[1]).fill(1));
     else if(name==='attention_mask'||name==='decoder_attention_mask')feed[name]=ids(Array(generated.length).fill(1));
     else throw Error('Unsupported uncached decoder input '+name);
    }
    out=await decoder.run(feed);
    const logits=out.logits;
    if(!logits||logits.dims.length!==3)throw Error('Missing decoder logits.');
    const vocab=logits.dims[2],offset=(logits.dims[1]-1)*vocab;let best=-1,value=-Infinity;
    for(let i=0;i<vocab;i++){if(i===pad||i===startToken&&i!==eos)continue;const v=logits.data[offset+i];if(v>value){best=i;value=v;}}
    if(best<0)throw Error('Invalid logits.');
    if(best===eos){ended=true;break;}
    generated.push(best);
    if(step%8===0)onProgress('Recognizing formula: '+(step+1)+' tokens');
   }finally{
    for(const tensor of Object.values(out||{}))tensor?.dispose?.();
    for(const tensor of Object.values(feed))if(tensor!==hidden)tensor?.dispose?.();
   }
  }
  return {actual:tokenizer.decode(generated,{skip_special_tokens:true}),ended};
 }finally{
  input.dispose?.();for(const tensor of Object.values(encoded||{}))tensor?.dispose?.();
 }
}
