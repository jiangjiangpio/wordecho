const fs=require('fs'),{config,events}=require('./defaults.cjs')
const icons=Object.fromEntries('blocks sliders-horizontal workflow download upload key-round settings-2 messages-square bot braces plus copy trash-2 rotate-ccw play check circle-x network chevron-right radio tower-control file-check-2 terminal users history scroll-text globe log-out pencil star save chevron-down shield-check menu'.split(' ').map(i=>[i,fs.readFileSync(`node_modules/lucide-static/icons/${i}.svg`,'utf8')]))
const read=p=>fs.readFileSync(p,'utf8')
for(const online of [false,true]){
 const html=read('editor.html.in').replace('/*data*/',()=>`const online=${online},defaults=${JSON.stringify(config)},events=${JSON.stringify(events)},icons=${JSON.stringify(icons)};`).replace('/*theme*/',()=>read('desk.css')).replace('/*app*/',()=>read('desk.js')+'\n'+(online?read('online.js')+'\nboot().catch(report)':`draw()`))+`<!--${read('node_modules/lucide-static/LICENSE').replaceAll('--','- -')}-->`
 new Function(html.split('<script>')[1].split('</script>')[0]);
 for(const path of online?['resources/web.html']:['WordEcho-Editor.html','release/WordEcho-Editor.html'])fs.writeFileSync(path,html)
}
