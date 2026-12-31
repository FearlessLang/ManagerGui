package fearlessPluginProject;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

final class AnswersTest{
  static List<String> tokens(String answer){
    var answers= new Answers(new ByteArrayInputStream(answer.getBytes()));
    var res= new ArrayList<String>();
    for (var t= answers.next(); t != null; t = answers.next()){ res.add((t.word() ? "word " : "text ")+t.text()); }
    return res;
  }
  @Test void aWordStandsBetweenTwoZeroBytesAndTheRestIsText(){
    assertEquals(List.of("word Applied\n", "text a\nb", "word Terminated\n"), tokens("\0Applied\n\0a\nb\0Terminated\n\0"));
  }
  @Test void twoZeroBytesAreOneZeroByteOfTheText(){ assertEquals(List.of("text a\0b"), tokens("a\0\0b")); }
  @Test void aWordThatTheEndCutsIsNoWord(){ assertEquals(List.of("text a"), tokens("a\0Termin")); }
  @Test void anAnswerOfTheManagerIsAnInfo(){
    assertEquals(Map.of("hello", "Str:\"/x/hello\""), Info.obj(Info.obj(Info.parse("t", "{\"available\":{\"hello\":\"Str:\\\"/x/hello\\\"\"},\"busy\":null}")).get("available")));
    assertEquals(Map.of(), Info.obj(Info.obj(Info.parse("t", "{\"available\":null,\"busy\":null}")).get("busy")));
    assertEquals(List.of(), Info.lst(Info.parse("t", "null")));
  }
}
