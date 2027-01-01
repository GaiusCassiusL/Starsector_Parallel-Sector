public class Load {
 public static void main(String[] args)throws Exception{
  for(String n:"Version title.C.for$Oo campaign.ai.TacticalModule BaseGameState campaign.CampaignState campaign.CampaignEngine campaign.BaseLocation campaign.BaseCampaignEntity campaign.fleet.CampaignFleet campaign.ai.ModularFleetAI campaign.econ.Economy combat.CombatState combat.CombatEngine api.impl.campaign.terrain.HyperspaceAutomaton api.util.Misc".split(" ")){
   var type=Class.forName("com.fs.starfarer."+n,false,Load.class.getClassLoader());
   System.out.println("LOAD "+n+" "+type.getDeclaredMethods().length);
  }
 }
}

