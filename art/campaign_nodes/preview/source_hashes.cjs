const fs=require('fs'),path=require('path'),crypto=require('crypto');
const root=path.resolve(__dirname,'../../..');
const resources='src/main/resources/data/radaraddon/campaign_structures';
const fixed=[
  'art/campaign_nodes/preview/layouts.json','art/campaign_nodes/preview/roads.json',
  'art/campaign_nodes/preview/index.html','art/campaign_nodes/preview/viewer.js','art/campaign_nodes/preview/java_models.js',
  'art/campaign_nodes/preview/capture.cjs','art/campaign_nodes/preview/video.cjs','art/campaign_nodes/preview/source_hashes.cjs',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignBatteryLayout.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignBatterySite.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignVillageLayout.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignVillageClusters.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignClusterPlan.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignClusterPiece.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignVillageTemplate.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignVillageSite.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignVillageData.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignVillageLink.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignVillageWrite.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignFortifications.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignBases.java',
  'src/main/java/com/yourname/radaraddon/campaign/CampaignVillages.java',
  'src/main/java/com/yourname/radaraddon/campaign/road/RoadSection.java',
  'src/main/java/com/yourname/radaraddon/campaign/road/RoadParams.java',
  'src/main/java/com/yourname/radaraddon/campaign/road/RoadPlanner.java',
  'src/main/java/com/yourname/radaraddon/campaign/road/RoadCenterline.java',
  'src/main/java/com/yourname/radaraddon/campaign/road/RoadKind.java',
  'src/main/java/com/yourname/radaraddon/client/model/CiwsTurretModel.java',
  'src/main/java/com/yourname/radaraddon/client/AiCiwsBlockEntityRenderer.java',
  'src/main/java/com/yourname/radaraddon/fleet/client/model/ModelP800TwinLauncher.java',
  'src/main/java/com/yourname/radaraddon/fleet/client/FleetModels.java',
  'src/main/java/com/yourname/radaraddon/fleet/FleetVisualFit.java',
  'tools/ai/export_campaign_node_roads.py','tools/ai/export_campaign_node_demo.py','tools/ai/build_campaign_fortifications.py',
  'tools/ai/build_campaign_clusters.py','tools/ai/test_campaign_villages.py','art/campaign_nodes/cluster_catalog.json'
];
function resourcesBelow(directory){return fs.readdirSync(path.join(root,directory),{withFileTypes:true}).flatMap(e=>e.isDirectory()?resourcesBelow(directory+'/'+e.name):e.name.endsWith('.json')?[directory+'/'+e.name]:[])}
function snapshot(){
  const files=[...fixed,...resourcesBelow(resources)].sort();
  return Object.fromEntries(files.map(name=>[name,crypto.createHash('sha256').update(fs.readFileSync(path.join(root,name))).digest('hex')]));
}
function unchanged(a,b=snapshot()){return JSON.stringify(a)===JSON.stringify(b)}
function exportCurrent(hashes=snapshot()){const inputs=JSON.parse(fs.readFileSync(path.join(root,'art/campaign_nodes/preview/layouts.json'),'utf8')).productionInputs;if(!inputs)return ['missing productionInputs'];return Object.keys(inputs).filter(name=>inputs[name]!==hashes[name])}
module.exports={snapshot,unchanged,exportCurrent};
