declare const __REGION__: typeof import('../../../../yourtrip-backend/src/main/resources/default-region.json')
export const region = __REGION__
export const scope = `Trong bán kính ${region.radius/1000} km từ ${region.center}`

function photo(index:number, file:string, author:string, version:string) {
  const place = region.places[index]
  return { id:place.id, name:place.name, image:'/images/'+file+'.jpg', credit:author,
    title:file+'.jpg', sourceUrl:'https://commons.wikimedia.org/wiki/File:'+file+'.jpg',
    license:'CC BY-SA '+version, licenseUrl:'https://creativecommons.org/licenses/by-sa/'+version+'/' }
}

export const slides = [
  photo(0,'Thap_Rua','Cyril Doussin','2.0'),
  photo(1,'Doan_Mon_Gate_1','Christophe95','4.0'),
  photo(2,'Dan_toc_hoc_1','Rungbachduong','3.0'),
]
export function Credit({slide=slides[0]}) {
  return <small className="hn-credit"><a href={slide.sourceUrl} target="_blank" rel="noreferrer">{slide.credit}</a> · <a href={slide.licenseUrl} target="_blank" rel="noreferrer">{slide.license}</a> · Ảnh đã thu nhỏ, cắt khung</small>
}
