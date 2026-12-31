/* MIT License
 *
 * Copyright 2014-2021 Sylvain Hallé
 *
 * Laboratoire d'informatique formelle
 * Université du Québec à Chicoutimi, Canada
 *
 * Permission is hereby granted, free of charge, to any person obtaining a
 * copy of this software and associated documentation files (the "Software"),
 * to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense,
 * and/or sell copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following conditions:
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to
 * deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or
 * sell copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL
 * THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
 * DEALINGS IN THE SOFTWARE.
 */
package ca.uqac.lif.bullwinkle;

import static org.junit.Assert.*;

import org.junit.Test;

import ca.uqac.lif.bullwinkle.BnfParser.ParseException;

public class BnfCliParserTest
{
	private static final String GRAMMAR = "<S>     := <param> <S> | <param> ;\n"
			+ "<param> := <p1> | <p2> ;\n"
			+ "<p1>    := -p <args1> ;\n"
			+ "<args1> := <num> <num> | zig <num>;\n"
			+ "<p2>    := ^foo(bar|baz)$;\n"
			+ "<num>   := ^\\d+$;";

	@Test
	public void repeatedParameters() throws Exception
	{
		BnfCliParser parser = new BnfCliParser();
		parser.setGrammar(GRAMMAR);
		ParseNode pair = parser.parseArguments(new String[] {"-p", "123", "45"});
		assertEquals("<S>", pair.getValue());
		ParseNode numbers = NodePath.getPathFirst(pair, "<S>.<param>.<p1>.<args1>");
		assertEquals("123", numbers.getChildren().get(0).getChildren().get(0).getToken());
		assertEquals("45", numbers.getChildren().get(1).getChildren().get(0).getToken());

		ParseNode single = parser.parseArguments(new String[] {"foobaz"});
		ParseNode word = NodePath.getPathFirst(single, "<S>.<param>.<p2>.*");
		assertEquals("foobaz", word.getToken());
		assertTrue(word.getChildren().get(0) instanceof CaptureBlockParseNode);
		assertEquals("baz", word.getChildren().get(0).getToken());

		ParseNode two = parser.parseArguments(new String[] {"foobar", "-p", "zig", "2"});
		assertEquals("bar", NodePath.getPathFirst(two, "<S>.<param>.<p2>.foobar.*").getToken());
		ParseNode three = parser.parseArguments(new String[] {"-p", "1", "2", "foobar", "-p", "zig", "34"});
		assertEquals("34", NodePath.getPathFirst(three, "<S>.<S>.<S>.<param>.<p1>.<args1>.<num>.*").getToken());
	}

	@Test
	public void rejectsPartialAndExtraArguments() throws Exception
	{
		BnfCliParser parser = new BnfCliParser();
		parser.setGrammar(GRAMMAR);
		assertNull(parser.parseArguments(new String[0]));
		assertNull(parser.parseArguments(new String[] {"-p", "1"}));
		assertNull(parser.parseArguments(new String[] {"-p", "1", "2x"}));
		assertNull(parser.parseArguments(new String[] {"-p1", "2"}));
		assertNull(parser.parseArguments(new String[] {"-p", "zig 2"}));
		assertNull(parser.parseArguments(new String[] {"foobar", "extra"}));
		assertNull(parser.parseArguments(new String[] {"foobaz "}));
		assertNotNull(parser.parseArguments(new String[] {"foobaz"}));
	}

	@Test
	public void argumentBoundariesAreSignificant() throws Exception
	{
		BnfCliParser parser = new BnfCliParser();
		parser.setGrammar("<S> := a b;");
		assertNull(parser.parseArguments(new String[] {"ab"}));
		assertNull(parser.parseArguments(new String[] {"a b"}));
		assertNull(parser.parseArguments(new String[] {"a ", "b"}));
		assertNotNull(parser.parseArguments(new String[] {"a", "b"}));
		assertNotNull(parser.parse("ab"));
	}

	@Test
	public void emptyArgumentIsDifferentFromEpsilon() throws Exception
	{
		BnfCliParser parser = new BnfCliParser();
		parser.setGrammar("<S> := <optional> <value> ;\n<optional> := -n | ε;\n<value> := ^(.*)$;");
		assertNull(parser.parseArguments(new String[0]));
		ParseNode empty = parser.parseArguments(new String[] {""});
		assertEquals("", NodePath.getPathFirst(empty, "<S>.<optional>.*").getToken());
		assertEquals("", NodePath.getPathFirst(empty, "<S>.<value>.*").getToken());
		String value = "  one two\t ";
		ParseNode named = parser.parseArguments(new String[] {"-n", value});
		assertEquals(value, NodePath.getPathFirst(named, "<S>.<value>.*").getToken());
		assertNull(parser.parseArguments(new String[] {"-n", "one", "two"}));
		parser.setStartRule("<optional>");
		assertNotNull(parser.parseArguments(new String[0]));
		assertNull(parser.parseArguments(new String[] {""}));
	}

	@Test
	public void capturesComeFromTheWholeMatch() throws Exception
	{
		BnfCliParser parser = new BnfCliParser();
		parser.setGrammar("<S> := ^(a|ab)(c?);");
		ParseNode word = parser.parseArguments(new String[] {"abc"}).getChildren().get(0);
		assertEquals("ab", word.getChildren().get(0).getToken());
		assertEquals("c", word.getChildren().get(1).getToken());
		assertNull(parser.parseArguments(new String[] {"abcd"}));
	}

	@Test
	public void retriesNestedAlternativesWhenTheSuffixFails() throws Exception
	{
		BnfCliParser parser = new BnfCliParser();
		parser.setGrammar("<S> := <choice> end;\n<choice> := a | a b | a b end;");
		ParseNode tree = parser.parseArguments(new String[] {"a", "b", "end"});
		assertEquals("<S>\n <choice>\n  a\n  b\n end\n", tree.toString());
		assertNotNull(parser.parseArguments(new String[] {"a", "b", "end", "end"}));
		assertNull(parser.parseArguments(new String[] {"a", "b", "end", "extra"}));
	}

	@Test
	public void retriesEarlierRulesAndPreservesAlternativeOrder() throws Exception
	{
		BnfCliParser parser = new BnfCliParser();
		parser.setGrammar("<S> := <left> <right>;\n<left> := a b | a;\n<right> := b | b c | c;");
		ParseNode shorter = parser.parseArguments(new String[] {"a", "b"});
		assertEquals("<S>\n <left>\n  a\n <right>\n  b\n", shorter.toString());
		ParseNode first = parser.parseArguments(new String[] {"a", "b", "c"});
		assertEquals("<S>\n <left>\n  a\n  b\n <right>\n  c\n", first.toString());
	}

	@Test(expected = ParseException.class)
	public void honoursRecursionLimit() throws Exception
	{
		BnfCliParser parser = new BnfCliParser();
		parser.setMaxRecursionSteps(2);
		parser.setGrammar("<S> := <S> x;");
		parser.parseArguments(new String[] {"x"});
	}

	@Test(expected = ParseException.class)
	public void missingRule() throws Exception
	{
		BnfCliParser parser = new BnfCliParser();
		parser.setGrammar("<S> := <missing>;");
		parser.parseArguments(new String[] {"x"});
	}
}
