import { useEffect } from 'react'

const ease = 'cubic-bezier(.2,.75,.25,1)'
const reduced = () => matchMedia('(prefers-reduced-motion: reduce)').matches

export function Skeleton({cards=false,label='Đang tải…'}){
  return <div className={cards?'skeleton tiles':'skeleton'} role="status" aria-label={label}>
    {[0,1,2].map(i=><div key={i} aria-hidden="true"><i/><i/></div>)}
  </div>
}

// Observe only newly mounted content. Without animation support the DOM stays visible.
export function Reveals(){
  useEffect(()=>{
    if(!window.IntersectionObserver || !Element.prototype.animate) return
    const seen=new WeakSet<Element>()
    const observer=new IntersectionObserver(entries=>{
      let index=0
      for(const entry of entries){
        if(!entry.isIntersecting) continue
        const node=entry.target
        observer.unobserve(node)
        if(reduced() || node.matches(':focus-within')) continue
        node.animate([{opacity:0,transform:'translateY(16px)'},{opacity:1,transform:'none'}],
          {duration:360,delay:Math.min(index++,4)*45,easing:ease,fill:'backwards'})
      }
    })
    const selector='.place-card,.example,.saved li,.metrics>*,.ranking,.trip-day,.preview-day'
    function watch(el:Element){
      if(!seen.has(el)){seen.add(el);observer.observe(el)}
    }
    function scan(el:Element){
      if(el.matches(selector))watch(el)
      el.querySelectorAll(selector).forEach(watch)
    }
    const root=document.getElementById('root')!
    scan(root)
    const changes=new MutationObserver(records=>{
      for(const r of records){
        r.removedNodes.forEach(n=>{
          if(n instanceof Element && !n.isConnected){
            observer.unobserve(n)
            n.querySelectorAll(selector).forEach(e=>observer.unobserve(e))
          }
        })
        r.addedNodes.forEach(n=>{if(n instanceof Element)scan(n)})
      }
    })
    changes.observe(root,{childList:true,subtree:true})
    return ()=>{observer.disconnect();changes.disconnect()}
  },[])
  return null
}

export function captureRows(){
  if(reduced() || !Element.prototype.animate)return
  const rows=()=>Array.from(document.querySelectorAll<HTMLElement>('.trip-day [data-row],.trip-day form'))
  const previous=new Map(rows().map(n=>[n,n.getBoundingClientRect().top+window.scrollY]))
  return ()=>{
    const positions=rows().map(n=>({n,old:previous.get(n),top:n.getBoundingClientRect().top+window.scrollY}))
    for(const {n,old,top} of positions){
      if(old===top)continue
      const start=old===undefined?{opacity:0,transform:'translateY(12px)'}:
        {transform:'translateY('+Math.max(-80,Math.min(80,old-top))+'px)'}
      n.animate([start,{opacity:1,transform:'none'}],{duration:240,easing:ease})
    }
  }
}
