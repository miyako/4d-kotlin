Class extends DataClass

// REST POST bodies are positional argument lists, so this fixture's sum takes
// two numeric arguments rather than a single collection.
exposed Function sum($a : Real; $b : Real) -> $total : Real
	$total:=$a+$b
