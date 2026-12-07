package com.listeningmarker.app;
import java.util.*;
public class ReferenceMatchTest{
 public static void main(String[] args){
  List<String> cues=Arrays.asList("The researchers found a new way to save water.","This sentence has no match at all.");
  String ref="The researchers found a better way to save water.";
  ArrayList<ReferenceMatch.Proposal> p=ReferenceMatch.compare(cues,ref);
  if(p.size()!=1||!p.get(0).text.contains("better")||p.get(0).index!=0)throw new AssertionError("Expected one supported correction: "+p.size());
  if(!ReferenceMatch.compare(cues,ref+" "+ref).isEmpty())throw new AssertionError("Repeated ambiguous reference must not be accepted");
  if(!ReferenceMatch.compare(cues,"Entirely unrelated text about cooking dinner.").isEmpty())throw new AssertionError("Unrelated reference");
  System.out.println("Reference match tests passed");
 }
}