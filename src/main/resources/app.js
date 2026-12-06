document.querySelectorAll('[data-back]').forEach(b=>b.addEventListener('click',()=>history.back()));
document.querySelectorAll('[data-confirm]').forEach(b=>b.addEventListener('click',e=>{
  if(!confirm(b.dataset.confirm))e.preventDefault();
}));
const type=document.querySelector('#question-type');
if(type){
  const correct=document.querySelector('#correct-answer');
  const update=()=>{
    const tf=type.value==='TF';
    document.querySelector('#choice-fields').hidden=tf;
    document.querySelectorAll('[data-choice]').forEach(f=>{f.required=!tf;f.disabled=tf;});
    const value=correct.value;
    correct.replaceChildren(...(tf?['True','False']:['A','B','C','D']).map(v=>{
      const option=document.createElement('option');option.value=v;option.textContent=v;return option;
    }));
    if([...correct.options].some(o=>o.value===value))correct.value=value;
  };
  update();type.addEventListener('change',update);
}
const attempt=document.querySelector('#attempt-form');
if(attempt){
  const form=attempt.closest('form');
  const status=document.querySelector('#save-status');
  const timer=document.querySelector('#timer');
  const progress=document.querySelector('#progress-bar');
  const remainingAtLoad=Number(attempt.dataset.deadline)-Number(attempt.dataset.serverNow);
  const loadedAt=performance.now();
  let revision=0, savedRevision=0, saving=false, finishing=false;
  const update=()=>{
    const answered=attempt.querySelectorAll('input:checked').length;
    progress.value=answered;
    document.querySelector('#progress').textContent=answered+' of '+progress.max+' answered';
  };
  async function save(){
    if(saving||finishing||revision===savedRevision)return;
    saving=true;const current=revision;
    status.textContent='Saving your answers…';
    try{
      const response=await fetch('/save',{method:'POST',body:new URLSearchParams(new FormData(form))});
      if(!response.ok)throw new Error('Save failed');
      savedRevision=current;
      status.textContent='All answers saved.';
    }catch{
      status.textContent='Connection interrupted. Keep this page open; retrying…';
    }finally{
      saving=false;
      if(revision!==savedRevision)setTimeout(save,2000);
    }
  }
  form.addEventListener('change',()=>{revision++;update();save();});
  form.addEventListener('submit',()=>{finishing=true;});
  const tick=()=>{
    const seconds=Math.max(0,Math.ceil((remainingAtLoad-(performance.now()-loadedAt))/1000));
    timer.textContent=Math.floor(seconds/60)+':'+String(seconds%60).padStart(2,'0');
    timer.classList.toggle('danger',seconds<=60);
    if(seconds===0&&!finishing){
      finishing=true;
      status.textContent='Time is up. Opening your result…';
      form.submit();
    }
  };
  update();tick();setInterval(tick,500);setInterval(save,5000);
  window.addEventListener('beforeunload',e=>{
    if(!finishing && revision!==savedRevision){e.preventDefault();e.returnValue='';}
  });
}
