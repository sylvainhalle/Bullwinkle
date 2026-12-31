/* MIT License
 *
 * Copyright 2014-2021 Sylvain Hallé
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

import java.util.Iterator;
import java.util.regex.Matcher;

/**
 * Parses the argument array passed to a Java program using a BNF grammar.
 * Arguments keep their original boundaries and whitespace.
 */
public class BnfCliParser extends BnfParser
{
	private static final long serialVersionUID = 1L;

	/**
	 * Parses a complete argument list. A literal or regular expression
	 * consumes one argument, even if its value is empty. Epsilon consumes
	 * none. Alternatives are tried in grammar order until the entire input
	 * matches.
	 * @param args The arguments as received by {@code main}
	 * @return The root of the parse tree, or {@code null} on a mismatch
	 * @throws ParseException If a rule is missing or the recursion limit
	 *   is exceeded
	 */
	public ParseNode parseArguments(String[] args) throws ParseException
	{
		RuleMatch match = new RuleMatch(resolveStartRule(), 0, 0);
		ParseNode root;
		do
		{
			root = match.next(args);
		}
		while (root != null && match.m_end != args.length);
		return root;
	}

	/**
	 * Enumerates matches of one rule starting at a fixed argument. A caller
	 * can request another match if a later token fails. Only nested rules
	 * need recursive calls. Siblings are matched in a loop.
	 */
	private class RuleMatch
	{
		private final String m_name;
		private final Iterator<TokenString> m_alternatives;
		private final int m_start;
		private final int m_level;
		private int m_end;

		// Each token has a child slot. Non-terminals also have a rule
		// to resume when a later token fails to match.
		private Token[] m_tokens;
		private RuleMatch[] m_choices;
		private ParseNode[] m_children;
		private int m_index = -1;

		RuleMatch(BnfRule rule, int start, int level) throws ParseException
		{
			checkRecursionDepth(level);
			m_name = rule.getLeftHandSide().getName();
			m_alternatives = rule.getAlternatives().iterator();
			m_start = start;
			m_level = level;
		}

		ParseNode next(String[] args) throws ParseException
		{
			while (m_index >= 0 || m_alternatives.hasNext())
			{
				if (m_index < 0)
				{
					m_tokens = m_alternatives.next().toArray(new Token[0]);
					m_choices = new RuleMatch[m_tokens.length];
					m_children = new ParseNode[m_tokens.length];
					m_index = 0;
					m_end = m_start;
				}
				if (m_index == m_tokens.length)
				{
					ParseNode node = new ParseNode(m_name);
					node.setValue(m_name);
					for (ParseNode child : m_children)
					{
						node.addChild(child);
					}
					backtrack();
					return node;
				}
				ParseNode child = matchToken(m_tokens[m_index], args);
				if (child == null)
				{
					backtrack();
				}
				else
				{
					m_children[m_index++] = child;
				}
			}
			return null;
		}

		private ParseNode matchToken(Token token, String[] args) throws ParseException
		{
			if (token instanceof EpsilonTerminalToken)
			{
				return new ParseNode("");
			}
			if (token instanceof TerminalToken)
			{
				if (m_end == args.length)
				{
					return null;
				}
				ParseNode child = matchArgument((TerminalToken) token, args[m_end]);
				if (child != null)
				{
					m_end++;
				}
				return child;
			}
			if (m_choices[m_index] == null)
			{
				BnfRule rule = getRule(token.getName());
				if (rule == null)
				{
					throw new ParseException("Cannot find rule for token " + token);
				}
				m_choices[m_index] = new RuleMatch(rule, m_end, m_level + 1);
			}
			RuleMatch choice = m_choices[m_index];
			ParseNode child = choice.next(args);
			if (child == null)
			{
				m_choices[m_index] = null;
			}
			else
			{
				m_end = choice.m_end;
			}
			return child;
		}

		// Only a non-terminal can offer another way to match the prefix.
		private void backtrack()
		{
			do
			{
				m_index--;
			}
			while (m_index >= 0 && m_choices[m_index] == null);
		}
	}

	private static ParseNode matchArgument(TerminalToken token, String argument)
	{
		if (!(token instanceof RegexTerminalToken))
		{
			return token.matches(new TerminalToken(argument)) ? new ParseNode(argument) : null;
		}
		// A prefix search can select a different alternative and capture groups.
		Matcher matcher = ((RegexTerminalToken) token).matcher(argument);
		if (!matcher.matches())
		{
			return null;
		}
		ParseNode node = new ParseNode(argument);
		for (int i = 1; i <= matcher.groupCount(); i++)
		{
			node.addChild(new CaptureBlockParseNode(matcher.group(i)));
		}
		return node;
	}
}
